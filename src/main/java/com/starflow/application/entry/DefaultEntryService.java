package com.starflow.application.entry;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.starflow.application.bill.BillService;
import com.starflow.application.bill.CreateBillCommand;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.Bill;
import com.starflow.domain.validation.Money;

/** Adapts the entry-page draft contract to the bill application service. */
public final class DefaultEntryService implements EntryService {
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private final BillService billService;

    public DefaultEntryService(BillService billService) {
        this.billService = Objects.requireNonNull(billService, "billService");
    }

    @Override
    public Result<EntrySubmission> submit(EntryDraft draft) {
        Objects.requireNonNull(draft, "draft");
        CreateBillCommand command;
        try {
            command = toCommand(draft);
        } catch (ValidationException exception) {
            return new Result.Failure<>(ErrorCode.VALIDATION_ERROR, exception.getMessage(),
                    List.of(new FieldError(exception.field(), exception.getMessage())),
                    null, null, exception);
        } catch (RuntimeException exception) {
            return new Result.Failure<>(ErrorCode.VALIDATION_ERROR, "草稿内容无法转换为账单。",
                    List.of(), null, null, exception);
        }

        Result<CommandSuccess<Bill>> result = billService.create(command);
        if (result instanceof Result.Success<CommandSuccess<Bill>> success) {
            Bill bill = success.value().value();
            return new Result.Success<>(new EntrySubmission(bill.id().toString()));
        }
        Result.Failure<CommandSuccess<Bill>> failure = (Result.Failure<CommandSuccess<Bill>>) result;
        return new Result.Failure<>(failure.code(), failure.message(), failure.fieldErrors(),
                failure.sourceRow(), failure.path(), failure.technicalCause());
    }

    private static CreateBillCommand toCommand(EntryDraft draft) {
        long amountCent = parseAmount(draft.amount());
        LocalDate date = parseDate(draft.date());
        LocalTime time = parseOptionalTime(draft.time());
        TimePrecision precision = time == null ? TimePrecision.DATE : TimePrecision.SECOND;
        if (draft.categoryId() == null) {
            throw new ValidationException("categoryId", "请选择分类。");
        }
        PaymentMethod paymentMethod = parsePaymentMethod(draft.paymentMethod());
        try {
            return new CreateBillCommand(draft.submissionId(), amountCent, draft.type(), date, time,
                    precision, draft.purpose(), draft.categoryId(), draft.tagIds(), paymentMethod,
                    draft.note());
        } catch (RuntimeException exception) {
            throw new ValidationException("draft", messageOr(exception, "草稿字段无效。"));
        }
    }

    private static long parseAmount(String amount) {
        try {
            return Money.parseCent(amount);
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("amount", messageOr(exception, "金额无效。"));
        }
    }

    private static LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ValidationException("date", "日期格式应为 yyyy-MM-dd。");
        }
    }

    private static LocalTime parseOptionalTime(String time) {
        if (time == null || time.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(time, TIME_FORMAT);
        } catch (DateTimeParseException exception) {
            throw new ValidationException("time", "时间格式应为 HH:mm:ss。");
        }
    }

    private static PaymentMethod parsePaymentMethod(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PaymentMethod.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("paymentMethod", "支付方式无效。");
        }
    }

    private static String messageOr(RuntimeException exception, String fallback) {
        return exception.getMessage() == null || exception.getMessage().isBlank()
                ? fallback : exception.getMessage();
    }

    private static final class ValidationException extends RuntimeException {
        private final String field;

        private ValidationException(String field, String message) {
            super(message);
            this.field = field;
        }

        private String field() {
            return field;
        }
    }
}
