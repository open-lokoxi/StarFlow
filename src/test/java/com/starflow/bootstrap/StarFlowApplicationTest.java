package com.starflow.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.entry.EntryDraft;
import com.starflow.application.entry.EntryService;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.Bill;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarFlowApplicationTest {
    @TempDir
    Path directory;

    @Test
    void initializesMissingLedgerThenReloadsItOnRestart() {
        AppPaths paths = new AppPaths(directory);
        AppContext context = StarFlowApplication.start(paths, DomainFixtures.CLOCK);
        assertSame(DomainFixtures.CLOCK, context.clock());
        assertEquals(0, context.snapshot().revision());
        assertEquals(10, context.snapshot().categoriesById().size());
        assertEquals(DomainFixtures.NOW.toLocalDate(), context.snapshot().data().settings().lastSelectedDate());
        assertTrue(Files.exists(paths.dataFile()));
        assertNotNull(context.billService());
        assertNotNull(context.metadataService());
        assertNotNull(context.entryService());

        closeContext(context);
        AppContext restarted = StarFlowApplication.start(paths, DomainFixtures.CLOCK);
        assertEquals(context.snapshot().data(), restarted.snapshot().data());
        closeContext(restarted);
    }

    @Test
    void initializesLedgerWhenClockHasSubsecondPrecision() {
        AppPaths paths = new AppPaths(directory);
        Clock clock = DomainFixtures.fixedClockAt(
                LocalDateTime.of(2026, 11, 19, 12, 34, 56, 789_000_000));

        AppContext context = StarFlowApplication.start(paths, clock);

        assertEquals(0, context.snapshot().data().savedAt().getNano());
        assertTrue(Files.exists(paths.dataFile()));
    }

    @Test
    void newBillSurvivesRestartAndRepeatedSubmissionStaysIdempotent() {
        AppPaths paths = new AppPaths(directory);
        AppContext context = StarFlowApplication.start(paths, DomainFixtures.CLOCK);
        UUID submissionId = UUID.randomUUID();
        UUID categoryId = context.snapshot().data().settings().defaultExpenseCategoryId();
        EntryDraft draft = new EntryDraft(submissionId, BillType.EXPENSE, "12.30",
                "2026-11-18", "", "lunch", categoryId, List.of(), "CASH", "note");

        Result<EntryService.EntrySubmission> submitted = context.entryService().submit(draft);
        EntryService.EntrySubmission submission = successValue(submitted);
        assertNotNull(submission.billId());

        closeContext(context);
        AppContext restarted = StarFlowApplication.start(paths, DomainFixtures.CLOCK);
        assertEquals(1, restarted.snapshot().data().bills().size());
        Bill bill = restarted.snapshot().data().bills().getFirst();
        assertEquals(submissionId, bill.submissionId());

        CreateBillCommand sameInput = new CreateBillCommand(submissionId, 1230, BillType.EXPENSE,
                bill.occurredAt().toLocalDate(), null, TimePrecision.DATE, "lunch", categoryId,
                List.of(), PaymentMethod.CASH, "note");
        Result<CommandSuccess<Bill>> repeated = restarted.billService().create(sameInput);
        CommandSuccess<Bill> value = successValue(repeated);
        assertFalse(value.committed());
        assertEquals(bill.id(), value.value().id());
        closeContext(restarted);
    }

    @Test
    void startupRefusesToInitializeOverBackupOrTemporaryEvidence() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.writeString(paths.backupFile(), "{}");

        StartupException exception = assertThrows(StartupException.class,
                () -> StarFlowApplication.start(paths, DomainFixtures.CLOCK));

        assertEquals(ErrorCode.STORAGE_READ_FAILED, exception.code());
        assertFalse(Files.exists(paths.dataFile()));
    }

    @Test
    void startupRefusesToInitializeOverRecoveryEvidence() throws Exception {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(paths.recoveryDirectory());

        StartupException exception = assertThrows(StartupException.class,
                () -> StarFlowApplication.start(paths, DomainFixtures.CLOCK));

        assertEquals(ErrorCode.STORAGE_READ_FAILED, exception.code());
        assertFalse(Files.exists(paths.dataFile()));
    }

    @Test
    void corruptMainIsNotOverwrittenOrAutoRecovered() throws Exception {
        AppPaths paths = new AppPaths(directory);
        AppContext context = StarFlowApplication.start(paths, DomainFixtures.CLOCK);
        closeContext(context);
        Files.writeString(paths.dataFile(), "{broken");

        StartupException exception = assertThrows(StartupException.class,
                () -> StarFlowApplication.start(paths, DomainFixtures.CLOCK));

        assertEquals(ErrorCode.STORAGE_READ_FAILED, exception.code());
        assertEquals("{broken", Files.readString(paths.dataFile()));
    }

    private static void closeContext(AppContext context) {
        if (context.instanceLock() != null) {
            context.instanceLock().close();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T successValue(Result<T> result) {
        Result.Success<T> success = (Result.Success<T>) assertInstanceOf(Result.Success.class, result);
        return success.value();
    }
}
