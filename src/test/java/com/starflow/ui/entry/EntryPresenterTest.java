package com.starflow.ui.entry;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.DeleteBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.bill.UpdateBillReferencesCommand;
import com.starflow.application.entry.EntryDraft;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.Bill;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class EntryPresenterTest {
    private static final UUID SUBMISSION_ID =
            UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID CATEGORY_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID TAG_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Test
    void submitBuildsCompleteCreateCommandAndDelegatesToBillService() {
        Bill bill = DomainFixtures.bill();
        Result<CommandSuccess<Bill>> expected = new Result.Success<>(
                CommandSuccess.committed(bill, 4, List.of()));
        RecordingBillService billService = new RecordingBillService(expected);
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> actual = presenter.submit(draft(
                "12.30", "2026-11-18", "08:30:00", "WECHAT"));

        assertSame(expected, actual);
        assertEquals(1, billService.createCalls);
        CreateBillCommand command = billService.lastCreateCommand;
        assertEquals(SUBMISSION_ID, command.submissionId());
        assertEquals(1230L, command.amountCent());
        assertEquals(BillType.EXPENSE, command.type());
        assertEquals(LocalDate.of(2026, 11, 18), command.occurredDate());
        assertEquals(LocalTime.of(8, 30), command.occurredTime());
        assertEquals(TimePrecision.SECOND, command.timePrecision());
        assertEquals("校园午餐", command.merchantOrPurpose());
        assertEquals(CATEGORY_ID, command.categoryId());
        assertEquals(List.of(TAG_ID), command.tagIds());
        assertEquals(PaymentMethod.WECHAT, command.paymentMethod());
        assertEquals("与同学用餐", command.note());
    }

    @Test
    void blankTimeAndPaymentUseDatePrecisionAndNullPayment() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        presenter.submit(draft("0.01", "2026-01-01", "", ""));

        CreateBillCommand command = billService.lastCreateCommand;
        assertEquals(TimePrecision.DATE, command.timePrecision());
        assertNull(command.occurredTime());
        assertNull(command.paymentMethod());
    }

    @Test
    void invalidAmountReturnsValidationFailureWithoutCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> result = presenter.submit(
                draft("12.345", "2026-11-18", "", ""));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("amount", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void invalidDateReturnsValidationFailureWithoutCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> result = presenter.submit(
                draft("12", "2026/11/18", "", ""));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("date", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void invalidTimeReturnsValidationFailureWithoutCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> result = presenter.submit(
                draft("12", "2026-11-18", "08:30", ""));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("time", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void missingCategoryReturnsValidationFailureWithoutCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> result = presenter.submit(new EntryDraft(
                SUBMISSION_ID, BillType.EXPENSE, "12", "2026-11-18", "", "午餐",
                null, List.of(), "", ""));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("categoryId", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void unknownPaymentMethodReturnsValidationFailureWithoutCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> result = presenter.submit(
                draft("12", "2026-11-18", "", "CARD"));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("paymentMethod", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void moreThanTenTagsAreRejectedBeforeCallingService() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);
        List<UUID> tags = IntStream.range(0, 11)
                .mapToObj(index -> UUID.randomUUID())
                .toList();

        Result<CommandSuccess<Bill>> result = presenter.submit(new EntryDraft(
                SUBMISSION_ID, BillType.EXPENSE, "12", "2026-11-18", "", "午餐",
                CATEGORY_ID, tags, "", ""));

        Result.Failure<?> failure = failureOf(result);
        assertEquals(ErrorCode.VALIDATION_ERROR, failure.code());
        assertEquals("tagIds", failure.fieldErrors().get(0).field());
        assertEquals(0, billService.createCalls);
    }

    @Test
    void serviceFailureIsReturnedUnchanged() {
        Result<CommandSuccess<Bill>> expected = Result.Failure.of(
                ErrorCode.SUBMISSION_CONFLICT, "相同提交号对应了不同内容。");
        RecordingBillService billService = new RecordingBillService(expected);
        EntryPresenter presenter = new EntryPresenter(billService);

        Result<CommandSuccess<Bill>> actual = presenter.submit(
                draft("12", "2026-11-18", "", ""));

        assertSame(expected, actual);
        assertEquals(1, billService.createCalls);
    }

    @Test
    void updateBuildsCompleteUpdateCommandWithBillIdentityAndRevision() {
        RecordingBillService billService = new RecordingBillService(success());
        EntryPresenter presenter = new EntryPresenter(billService);
        UUID billId = UUID.fromString("55555555-5555-4555-8555-555555555555");

        Result<CommandSuccess<Bill>> actual = presenter.update(
                draft("45.67", "2026-11-18", "12:13:14", "ALIPAY"), billId, 9);

        assertEquals(1, billService.updateCalls);
        assertEquals(0, billService.createCalls);
        assertSame(billService.updateResult, actual);
        UpdateBillCommand command = billService.lastUpdateCommand;
        assertEquals(billId, command.billId());
        assertEquals(9, command.baseRevision());
        assertEquals(4567L, command.amountCent());
        assertEquals(PaymentMethod.ALIPAY, command.paymentMethod());
        assertEquals(CATEGORY_ID, command.categoryId());
        assertEquals(List.of(TAG_ID), command.tagIds());
    }

    private static EntryDraft draft(String amount, String date, String time, String paymentMethod) {
        return new EntryDraft(SUBMISSION_ID, BillType.EXPENSE, amount, date, time,
                "校园午餐", CATEGORY_ID, List.of(TAG_ID), paymentMethod, "与同学用餐");
    }

    private static Result.Failure<?> failureOf(Result<?> result) {
        if (result instanceof Result.Failure<?> failure) {
            return failure;
        }
        throw new AssertionError("Expected failure but was " + result);
    }

    private static Result<CommandSuccess<Bill>> success() {
        return new Result.Success<>(CommandSuccess.committed(
                DomainFixtures.bill(), 1, List.of()));
    }

    private static final class RecordingBillService implements BillService {
        private final Result<CommandSuccess<Bill>> createResult;
        private CreateBillCommand lastCreateCommand;
        private UpdateBillCommand lastUpdateCommand;
        private final Result<CommandSuccess<Bill>> updateResult = success();
        private int createCalls;
        private int updateCalls;

        private RecordingBillService(Result<CommandSuccess<Bill>> createResult) {
            this.createResult = createResult;
        }

        @Override
        public Result<CommandSuccess<Bill>> create(CreateBillCommand command) {
            createCalls++;
            lastCreateCommand = command;
            return createResult;
        }

        @Override
        public Result<CommandSuccess<Bill>> update(UpdateBillCommand command) {
            updateCalls++;
            lastUpdateCommand = command;
            return updateResult;
        }

        @Override
        public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
            throw new UnsupportedOperationException("not used by entry presenter");
        }

        @Override
        public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
            throw new UnsupportedOperationException("not used by entry presenter");
        }
    }
}
