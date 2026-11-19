package com.starflow.domain.validation;

import java.util.Objects;
import java.util.regex.Pattern;

import com.starflow.domain.DomainValidationException;

public final class DomainChecks {
    private static final Pattern COLOR_HEX = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final Pattern SHA_256 = Pattern.compile("^[0-9a-f]{64}$");

    private DomainChecks() {
    }

    public static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new DomainValidationException(field, field + " 不能为空。");
        }
        return value;
    }

    public static String requireText(String value, String field, int maxCodePoints) {
        requireNonNull(value, field);
        String normalized = value.strip();
        if (normalized.isEmpty()) {
            throw new DomainValidationException(field, field + " 不能为空。");
        }
        requireCodePointLength(normalized, field, maxCodePoints);
        return normalized;
    }

    public static String optionalText(String value, String field, int maxCodePoints) {
        String normalized = Objects.requireNonNullElse(value, "").strip();
        requireCodePointLength(normalized, field, maxCodePoints);
        return normalized;
    }

    public static void requireCodePointRange(String value, String field, int min, int max) {
        requireNonNull(value, field);
        int length = value.codePointCount(0, value.length());
        if (length < min || length > max) {
            throw new DomainValidationException(field,
                    field + " 长度必须在 " + min + " 到 " + max + " 个字符之间。");
        }
    }

    public static void requireCodePointLength(String value, String field, int max) {
        requireCodePointRange(value, field, 0, max);
    }

    public static String requireColorHex(String value, String field) {
        String normalized = requireNonNull(value, field);
        if (!COLOR_HEX.matcher(normalized).matches()) {
            throw new DomainValidationException(field, field + " 必须为 #RRGGBB 格式。");
        }
        return normalized.toUpperCase();
    }

    public static String requirePathFreeFileName(String value, String field) {
        String fileName = requireText(value, field, 255);
        if (fileName.contains("/") || fileName.contains("\\")) {
            throw new DomainValidationException(field, field + " 只能是文件名，不能包含路径。");
        }
        return fileName;
    }

    public static String optionalDeduplicationKey(String value, String field) {
        if (value == null) {
            return null;
        }
        if (!SHA_256.matcher(value).matches()) {
            throw new DomainValidationException(field, field + " 必须为 64 位小写 SHA-256 十六进制字符串。");
        }
        return value;
    }

    public static int requireNonNegative(int value, String field) {
        if (value < 0) {
            throw new DomainValidationException(field, field + " 不能为负数。");
        }
        return value;
    }

    public static int requirePositive(int value, String field) {
        if (value <= 0) {
            throw new DomainValidationException(field, field + " 必须大于 0。");
        }
        return value;
    }

    public static long requireAmountCent(long amountCent) {
        if (amountCent < Money.MIN_AMOUNT_CENT || amountCent > Money.MAX_AMOUNT_CENT) {
            throw new DomainValidationException("amountCent", "金额必须在 0.01 到 90000000000.00 元之间。");
        }
        return amountCent;
    }
}
