package com.starflow.domain.validation;

import java.math.BigDecimal;
import java.util.regex.Pattern;

public final class Money {
    public static final long MIN_AMOUNT_CENT = 1L;
    public static final long MAX_AMOUNT_CENT = 9_000_000_000_000L;
    private static final Pattern DECIMAL_AMOUNT = Pattern.compile("[0-9]+(?:[.][0-9]{1,2})?");

    private Money() {
    }

    public static long parseCent(String input) {
        if (input == null || !DECIMAL_AMOUNT.matcher(input).matches()) {
            throw new IllegalArgumentException("金额必须为普通十进制数字，最多两位小数。");
        }

        try {
            long amountCent = new BigDecimal(input).movePointRight(2).longValueExact();
            if (amountCent < 1 || amountCent > MAX_AMOUNT_CENT) {
                throw new IllegalArgumentException("金额必须在 0.01 到 90000000000.00 元之间。");
            }
            return amountCent;
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("金额超出允许范围。", exception);
        }
    }

    public static String formatCent(long amountCent) {
        return BigDecimal.valueOf(amountCent, 2).toPlainString();
    }
}
