package com.starflow.infrastructure.importer;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;

/**
 * 导入字段的纯解析工具：日期时间、金额（元→分）、收支类型、支付方式。
 *
 * <p>只做格式解析，不做业务判断；解析失败一律返回空值，由调用方写成逐行错误，避免整批解析中断。
 * 金额保留正负号，退款/冲正等负值由调用方标记为需人工处理，不取绝对值猜测收支方向。
 */
public final class ImportValues {
    private static final Pattern DATE_TIME = Pattern.compile(
            "^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?$");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})$");
    private static final Pattern MONEY = Pattern.compile("^[+-]?\\d+(?:\\.\\d{1,2})?$");
    private static final Pattern TIME_ONLY = Pattern.compile("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?$");

    private ImportValues() {
    }

    public record ParsedDateTime(LocalDate date, LocalTime time) {
    }

    /** 解析“2026-01-02 12:30:00”“2026/1/2”“20260102”等常见导出格式。 */
    public static Optional<ParsedDateTime> parseDateTime(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String value = text.strip();
        Matcher matcher = DATE_TIME.matcher(value);
        try {
            if (matcher.matches()) {
                LocalDate date = LocalDate.of(
                        Integer.parseInt(matcher.group(1)),
                        Integer.parseInt(matcher.group(2)),
                        Integer.parseInt(matcher.group(3)));
                if (matcher.group(4) == null) {
                    return Optional.of(new ParsedDateTime(date, null));
                }
                LocalTime time = LocalTime.of(
                        Integer.parseInt(matcher.group(4)),
                        Integer.parseInt(matcher.group(5)),
                        matcher.group(6) == null ? 0 : Integer.parseInt(matcher.group(6)));
                return Optional.of(new ParsedDateTime(date, time));
            }
            Matcher compact = COMPACT_DATE.matcher(value);
            if (compact.matches()) {
                return Optional.of(new ParsedDateTime(LocalDate.of(
                        Integer.parseInt(compact.group(1)),
                        Integer.parseInt(compact.group(2)),
                        Integer.parseInt(compact.group(3))), null));
            }
        } catch (DateTimeException exception) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    /** 解析 HH:mm[:ss] 纯时间文本，供行内编辑后重新校验使用。 */
    public static Optional<LocalTime> parseTime(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = TIME_ONLY.matcher(text.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalTime.of(
                    Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)),
                    matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3))));
        } catch (DateTimeException exception) {
            return Optional.empty();
        }
    }

    /** 解析金额为分；保留正负号，无法识别返回空。 */
    public static Optional<Long> parseAmountCent(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String cleaned = text.strip()
                .replace("¥", "")
                .replace("￥", "")
                .replace(",", "")
                .replace("，", "")
                .replace(" ", "");
        if (!MONEY.matcher(cleaned).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new BigDecimal(cleaned).movePointRight(2).longValueExact());
        } catch (ArithmeticException exception) {
            return Optional.empty();
        }
    }

    /** 解析收支类型；无法识别返回 null（“不计收支/中性交易”也返回 null，由调用方区分原因）。 */
    public static BillType parseType(String text) {
        if (text == null) {
            return null;
        }
        String value = text.strip().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "收入", "收", "入账", "收款", "income" -> BillType.INCOME;
            case "支出", "支", "出账", "付款", "expense" -> BillType.EXPENSE;
            default -> null;
        };
    }

    /** 平台是否把该行标为不计收支/中性交易。 */
    public static boolean isNeutralType(String text) {
        if (text == null) {
            return false;
        }
        String value = text.strip();
        return value.contains("不计收支") || value.contains("中性");
    }

    /** 按关键字识别支付方式；空值返回 null（Bill.paymentMethod 允许为空）。 */
    public static PaymentMethod parsePaymentMethod(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.strip();
        if (value.contains("微信")) {
            return PaymentMethod.WECHAT;
        }
        if (value.contains("支付宝") || value.contains("余额宝") || value.contains("花呗")) {
            return PaymentMethod.ALIPAY;
        }
        if (value.contains("银行") || value.contains("储蓄卡") || value.contains("信用卡")
                || value.contains("借记卡")) {
            return PaymentMethod.BANK_CARD;
        }
        if (value.contains("现金")) {
            return PaymentMethod.CASH;
        }
        return PaymentMethod.OTHER;
    }
}
