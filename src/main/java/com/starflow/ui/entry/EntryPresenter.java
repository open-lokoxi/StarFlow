package com.starflow.ui.entry;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Objects;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.bill.UpdateBillCommand;
import com.starflow.application.entry.EntryDraft;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.Bill;
import com.starflow.domain.validation.Money;

/**
 * 把记一笔表单草稿转换为新增账单命令，并调用正式账单写入入口。
 *
 * <p>本类不清理草稿、不切换页面，也不解释成功/失败提示；这些由页面流程负责。
 */
public final class EntryPresenter {
    private static final DateTimeFormatter STRICT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private final BillService billService;

    public EntryPresenter(BillService billService) {
        this.billService = Objects.requireNonNull(billService, "billService");
    }

    public Result<CommandSuccess<Bill>> submit(EntryDraft draft) {
        Objects.requireNonNull(draft, "draft");
        ParsedEntry parsed;
        try {
            parsed = parse(draft);
        } catch (InvalidEntryInput exception) {
            return validationFailure(exception);
        }

        CreateBillCommand command = new CreateBillCommand(draft.submissionId(), parsed.amountCent(),
                parsed.type(), parsed.occurredDate(), parsed.occurredTime(), parsed.timePrecision(),
                parsed.purpose(), parsed.categoryId(), parsed.tagIds(), parsed.paymentMethod(),
                parsed.note());

        try {
            Result<CommandSuccess<Bill>> result = billService.create(command);
            if (result == null) {
                return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "保存服务未返回结果。");
            }
            return result;
        } catch (RuntimeException exception) {
            return new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                    "保存服务异常；当前草稿应保留。", List.of(), null, null, exception);
        }
    }

    /**
     * Builds an update command from the same page fields. The page supplies the
     * bill identity and revision it loaded so the service can reject stale edits.
     */
    public Result<CommandSuccess<Bill>> update(EntryDraft draft, java.util.UUID billId,
                                               long baseRevision) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(billId, "billId");
        ParsedEntry parsed;
        try {
            parsed = parse(draft);
        } catch (InvalidEntryInput exception) {
            return validationFailure(exception);
        }

        UpdateBillCommand command = new UpdateBillCommand(billId, baseRevision,
                parsed.amountCent(), parsed.type(), parsed.occurredDate(), parsed.occurredTime(),
                parsed.timePrecision(), parsed.purpose(), parsed.categoryId(), parsed.tagIds(),
                parsed.paymentMethod(), parsed.note());
        try {
            Result<CommandSuccess<Bill>> result = billService.update(command);
            if (result == null) {
                return Result.Failure.of(ErrorCode.INTERNAL_ERROR, "更新服务未返回结果。");
            }
            return result;
        } catch (RuntimeException exception) {
            return new Result.Failure<>(ErrorCode.INTERNAL_ERROR,
                    "更新服务异常；当前修改应保留。", List.of(), null, null, exception);
        }
    }

    private static ParsedEntry parse(EntryDraft draft) {
        long amountCent;
        try {
            amountCent = Money.parseCent(draft.amount().trim());
        } catch (IllegalArgumentException exception) {
            throw new InvalidEntryInput("amount", exception.getMessage(), exception);
        }

        LocalDate occurredDate;
        try {
            occurredDate = LocalDate.parse(draft.date().trim());
        } catch (DateTimeParseException exception) {
            throw new InvalidEntryInput("date", "日期格式应为 yyyy-MM-dd。", exception);
        }

        LocalTime occurredTime = null;
        TimePrecision timePrecision = TimePrecision.DATE;
        String timeText = draft.time().trim();
        if (!timeText.isEmpty()) {
            try {
                occurredTime = LocalTime.parse(timeText, STRICT_TIME_FORMAT);
                timePrecision = TimePrecision.SECOND;
            } catch (DateTimeParseException exception) {
                throw new InvalidEntryInput("time",
                        "时间格式应为 HH:mm:ss；留空表示只记录日期。", exception);
            }
        }

        String purpose = draft.purpose().trim();
        if (purpose.isEmpty()) {
            throw new InvalidEntryInput("merchantOrPurpose", "用途不能为空。", null);
        }
        if (draft.categoryId() == null) {
            throw new InvalidEntryInput("categoryId", "请选择分类。", null);
        }
        if (draft.tagIds().size() > Bill.MAX_TAGS) {
            throw new InvalidEntryInput("tagIds", "标签最多 10 个。", null);
        }

        PaymentMethod paymentMethod = parsePaymentMethod(draft.paymentMethod());
        return new ParsedEntry(amountCent, draft.type(), occurredDate, occurredTime, timePrecision,
                purpose, draft.categoryId(), draft.tagIds(), paymentMethod, draft.note());
    }

    private static PaymentMethod parsePaymentMethod(String value) {
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return PaymentMethod.valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            throw new InvalidEntryInput("paymentMethod", "支付方式无效，请重新选择。", exception);
        }
    }

    private static Result<CommandSuccess<Bill>> validationFailure(InvalidEntryInput exception) {
        return new Result.Failure<>(ErrorCode.VALIDATION_ERROR, exception.getMessage(),
                List.of(new FieldError(exception.field(), exception.getMessage())),
                null, null, exception);
    }

    private record ParsedEntry(long amountCent, com.starflow.domain.enums.BillType type,
                               LocalDate occurredDate, LocalTime occurredTime,
                               TimePrecision timePrecision, String purpose, java.util.UUID categoryId,
                               List<java.util.UUID> tagIds, PaymentMethod paymentMethod, String note) {
    }

    private static final class InvalidEntryInput extends RuntimeException {
        private final String field;

        private InvalidEntryInput(String field, String message, Throwable cause) {
            super(message, cause);
            this.field = Objects.requireNonNull(field, "field");
        }

        private String field() {
            return field;
        }
    }
}
