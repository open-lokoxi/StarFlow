package com.starflow.application.bill;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.starflow.application.commit.CommitCoordinator;
import com.starflow.application.commit.CommitSuccess;
import com.starflow.application.commit.CommandRejectedException;
import com.starflow.application.commit.SnapshotStore;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Tag;

/** Default DEV-07 bill use cases backed by the single commit coordinator. */
public final class DefaultBillService implements BillService {
    private final SnapshotStore snapshotStore;
    private final CommitCoordinator coordinator;
    private final Clock clock;

    public DefaultBillService(SnapshotStore snapshotStore, CommitCoordinator coordinator, Clock clock) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Result<CommandSuccess<Bill>> create(CreateBillCommand command) {
        Objects.requireNonNull(command, "command");
        // Serialize check-and-commit across every service sharing this snapshot store.
        synchronized (snapshotStore) {
            AppSnapshot current = snapshotStore.current();
            Bill existing = findBySubmissionId(current, command.submissionId());
            if (existing != null) {
                return idempotentOrConflict(existing, command, current.revision());
            }

            Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
                Bill raced = findBySubmissionId(snapshot, command.submissionId());
                if (raced != null) {
                    throw CommandRejectedException.field(ErrorCode.SUBMISSION_CONFLICT, "submissionId",
                            "该提交已存在且内容不一致，请保留当前草稿。");
                }
                validateNewReferences(snapshot, command);
                Bill bill = toNewBill(command);
                return withBills(snapshot.data(), append(snapshot.data().bills(), bill));
            });
            return mapCreatedBillCommit(commit, command.submissionId());
        }
    }

    @Override
    public Result<CommandSuccess<Bill>> update(UpdateBillCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            Bill existing = requireBill(snapshot, command.billId());
            validateUpdateReferences(snapshot, existing, command);
            LocalDateTime updatedAt = nowNotBefore(existing.createdAt());
            Bill updated = new Bill(existing.id(), existing.submissionId(), command.amountCent(),
                    command.type(), occurredAt(command.occurredDate(), command.occurredTime(),
                    command.timePrecision()), command.timePrecision(), command.merchantOrPurpose(),
                    command.categoryId(), command.tagIds(), command.paymentMethod(), command.note(),
                    existing.source(), existing.importBatchId(), existing.dedupKey(), existing.createdAt(),
                    updatedAt);
            return withBills(snapshot.data(), replace(snapshot.data().bills(), updated));
        });
        return mapBillCommit(commit, command.billId());
    }

    @Override
    public Result<CommandSuccess<Void>> delete(DeleteBillCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            requireBill(snapshot, command.billId());
            List<Bill> bills = snapshot.data().bills().stream()
                    .filter(bill -> !bill.id().equals(command.billId()))
                    .toList();
            return withBills(snapshot.data(), bills);
        });
        return mapVoidCommit(commit);
    }

    @Override
    public Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command) {
        Objects.requireNonNull(command, "command");
        Result<CommitSuccess> commit = coordinator.commit(snapshot -> {
            requireRevision(snapshot, command.baseRevision());
            List<Bill> updated = new ArrayList<>(snapshot.data().bills());
            for (UpdateBillReferencesCommand.Entry entry : command.entries()) {
                int index = indexOfBill(updated, entry.billId());
                Bill existing = index < 0 ? null : updated.get(index);
                if (existing == null) {
                    throw CommandRejectedException.field(ErrorCode.NOT_FOUND, "billId",
                            "要修改的账单已不存在，请刷新后重试。");
                }
                Category category = requireSelectableCategory(snapshot, entry.categoryId(), existing.type());
                requireSelectableTags(snapshot, entry.tagIds());
                updated.set(index, new Bill(existing.id(), existing.submissionId(), existing.amountCent(),
                        existing.type(), existing.occurredAt(), existing.timePrecision(),
                        existing.merchantOrPurpose(), category.id(), entry.tagIds(), existing.paymentMethod(),
                        existing.note(), existing.source(), existing.importBatchId(), existing.dedupKey(),
                        existing.createdAt(), nowNotBefore(existing.createdAt())));
            }
            return withBills(snapshot.data(), List.copyOf(updated));
        });
        return mapVoidCommit(commit);
    }

    private Result<CommandSuccess<Bill>> idempotentOrConflict(Bill existing, CreateBillCommand command,
                                                               long revision) {
        if (matches(existing, command)) {
            return new Result.Success<>(CommandSuccess.alreadyApplied(existing, revision));
        }
        return new Result.Failure<>(ErrorCode.SUBMISSION_CONFLICT,
                "同一 submissionId 对应的账单内容不一致，请保留当前草稿。",
                List.of(new com.starflow.application.result.FieldError("submissionId",
                        "同一 submissionId 对应的账单内容不一致。")),
                null, null, null);
    }

    private Result<CommandSuccess<Bill>> mapBillCommit(Result<CommitSuccess> result, UUID billId) {
        if (result instanceof Result.Success<CommitSuccess> success) {
            CommitSuccess commit = success.value();
            Bill bill = commit.snapshot().data().bills().stream()
                    .filter(value -> value.id().equals(billId))
                    .findFirst()
                    .orElseThrow();
            return new Result.Success<>(CommandSuccess.committed(bill, commit.newRevision(),
                    commit.notificationFailures()));
        }
        return copyFailure((Result.Failure<CommitSuccess>) result);
    }

    private Result<CommandSuccess<Bill>> mapCreatedBillCommit(Result<CommitSuccess> result,
                                                              UUID submissionId) {
        if (result instanceof Result.Success<CommitSuccess> success) {
            CommitSuccess commit = success.value();
            Bill bill = commit.snapshot().data().bills().stream()
                    .filter(value -> value.submissionId().equals(submissionId))
                    .findFirst()
                    .orElseThrow();
            return new Result.Success<>(CommandSuccess.committed(bill, commit.newRevision(),
                    commit.notificationFailures()));
        }
        return copyFailure((Result.Failure<CommitSuccess>) result);
    }

    private static Result<CommandSuccess<Void>> mapVoidCommit(Result<CommitSuccess> result) {
        if (result instanceof Result.Success<CommitSuccess> success) {
            CommitSuccess commit = success.value();
            return new Result.Success<>(CommandSuccess.committed(null, commit.newRevision(),
                    commit.notificationFailures()));
        }
        return copyFailure((Result.Failure<CommitSuccess>) result);
    }

    private static <T> Result.Failure<CommandSuccess<T>> copyFailure(Result.Failure<CommitSuccess> failure) {
        return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                failure.sourceRow(), failure.path(), failure.technicalCause());
    }

    private void validateNewReferences(AppSnapshot snapshot, CreateBillCommand command) {
        Category category = requireSelectableCategory(snapshot, command.categoryId(), command.type());
        if (!category.scope().supports(command.type())) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "分类与收支类型不兼容。");
        }
        requireSelectableTags(snapshot, command.tagIds());
        requireDate(command.occurredDate());
    }

    private void validateUpdateReferences(AppSnapshot snapshot, Bill existing, UpdateBillCommand command) {
        Category category = snapshot.categoriesById().get(command.categoryId());
        if (category == null) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "所选分类不存在。");
        }
        if (!category.scope().supports(command.type())) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "分类与收支类型不兼容。");
        }
        boolean categoryChanged = !category.id().equals(existing.categoryId());
        if (categoryChanged && !category.enabled()) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "新选分类必须是启用状态。");
        }

        Set<UUID> previousTags = new HashSet<>(existing.tagIds());
        for (UUID tagId : command.tagIds()) {
            Tag tag = snapshot.tagsById().get(tagId);
            if (tag == null) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "tagIds",
                        "所选标签不存在。");
            }
            if (!tag.enabled() && !previousTags.contains(tagId)) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "tagIds",
                        "新增标签必须是启用状态。");
            }
        }
        requireDate(command.occurredDate());
    }

    private Category requireSelectableCategory(AppSnapshot snapshot, UUID categoryId, BillType type) {
        Category category = snapshot.categoriesById().get(categoryId);
        if (category == null) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "所选分类不存在。");
        }
        if (!category.enabled()) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "新选分类必须是启用状态。");
        }
        if (!category.scope().supports(type)) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "categoryId",
                    "分类与收支类型不兼容。");
        }
        return category;
    }

    private void requireSelectableTags(AppSnapshot snapshot, List<UUID> tagIds) {
        for (UUID tagId : tagIds) {
            Tag tag = snapshot.tagsById().get(tagId);
            if (tag == null) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "tagIds",
                        "所选标签不存在。");
            }
            if (!tag.enabled()) {
                throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "tagIds",
                        "新选标签必须是启用状态。");
            }
        }
    }

    private void requireDate(LocalDate date) {
        if (date.isAfter(LocalDate.now(clock))) {
            throw CommandRejectedException.field(ErrorCode.VALIDATION_ERROR, "occurredAt",
                    "首版不允许记录未来日期。");
        }
    }

    private static void requireRevision(AppSnapshot snapshot, long baseRevision) {
        if (snapshot.revision() != baseRevision) {
            throw CommandRejectedException.of(ErrorCode.STALE_SNAPSHOT,
                    "账本已发生变化，请刷新后重新确认。");
        }
    }

    private static Bill requireBill(AppSnapshot snapshot, UUID billId) {
        return snapshot.data().bills().stream()
                .filter(bill -> bill.id().equals(billId))
                .findFirst()
                .orElseThrow(() -> CommandRejectedException.field(ErrorCode.NOT_FOUND, "billId",
                        "账单已不存在，请刷新后重试。"));
    }

    private static Bill findBySubmissionId(AppSnapshot snapshot, UUID submissionId) {
        return snapshot.data().bills().stream()
                .filter(bill -> bill.submissionId().equals(submissionId))
                .findFirst()
                .orElse(null);
    }

    private Bill toNewBill(CreateBillCommand command) {
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        return new Bill(UUID.randomUUID(), command.submissionId(), command.amountCent(), command.type(),
                occurredAt(command.occurredDate(), command.occurredTime(), command.timePrecision()),
                command.timePrecision(), command.merchantOrPurpose(), command.categoryId(),
                command.tagIds(), command.paymentMethod(), command.note(), BillSource.MANUAL,
                null, null, now, now);
    }

    private static LocalDateTime occurredAt(LocalDate date, LocalTime time, TimePrecision precision) {
        return precision == TimePrecision.DATE ? date.atStartOfDay() : date.atTime(time);
    }

    private LocalDateTime nowNotBefore(LocalDateTime createdAt) {
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        return now.isBefore(createdAt) ? createdAt : now;
    }

    private static boolean matches(Bill bill, CreateBillCommand command) {
        return bill.source() == BillSource.MANUAL
                && bill.importBatchId() == null
                && bill.amountCent() == command.amountCent()
                && bill.type() == command.type()
                && bill.occurredAt().equals(occurredAt(command.occurredDate(), command.occurredTime(),
                        command.timePrecision()))
                && bill.timePrecision() == command.timePrecision()
                && bill.merchantOrPurpose().equals(command.merchantOrPurpose().strip())
                && bill.categoryId().equals(command.categoryId())
                && tagsMatch(bill.tagIds(), command.tagIds())
                && Objects.equals(bill.paymentMethod(), command.paymentMethod())
                && bill.note().equals(command.note().strip());
    }

    private static boolean tagsMatch(List<UUID> left, List<UUID> right) {
        return sortedTags(left).equals(sortedTags(right));
    }

    private static List<UUID> sortedTags(List<UUID> ids) {
        return ids.stream().sorted(Comparator.naturalOrder()).toList();
    }

    private static <T> List<T> append(List<T> values, T value) {
        List<T> copy = new ArrayList<>(values);
        copy.add(value);
        return List.copyOf(copy);
    }

    private static List<Bill> replace(List<Bill> values, Bill replacement) {
        List<Bill> copy = new ArrayList<>(values);
        int index = indexOfBill(copy, replacement.id());
        if (index < 0) {
            throw new IllegalStateException("bill disappeared during candidate construction");
        }
        copy.set(index, replacement);
        return List.copyOf(copy);
    }

    private static int indexOfBill(List<Bill> bills, UUID billId) {
        for (int index = 0; index < bills.size(); index++) {
            if (bills.get(index).id().equals(billId)) {
                return index;
            }
        }
        return -1;
    }

    private static AppData withBills(AppData data, List<Bill> bills) {
        return new AppData(data.schemaVersion(), data.savedAt(), bills, data.categories(),
                data.tags(), data.importBatches(), data.settings());
    }
}
