package com.starflow.infrastructure.importer;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportValuesTest {
    @Test
    void parsesDateTimeVariants() {
        ImportValues.ParsedDateTime full = ImportValues.parseDateTime("2026-11-18 12:10:05").orElseThrow();
        assertEquals(LocalDate.of(2026, 11, 18), full.date());
        assertEquals(LocalTime.of(12, 10, 5), full.time());

        ImportValues.ParsedDateTime dateOnly = ImportValues.parseDateTime("2026/1/2").orElseThrow();
        assertEquals(LocalDate.of(2026, 1, 2), dateOnly.date());
        assertNull(dateOnly.time());

        ImportValues.ParsedDateTime compact = ImportValues.parseDateTime("20260102").orElseThrow();
        assertEquals(LocalDate.of(2026, 1, 2), compact.date());

        ImportValues.ParsedDateTime minutes = ImportValues.parseDateTime("2026-11-18 8:05").orElseThrow();
        assertEquals(LocalTime.of(8, 5), minutes.time());
    }

    @Test
    void rejectsImpossibleDates() {
        assertTrue(ImportValues.parseDateTime("2026-02-30").isEmpty());
        assertTrue(ImportValues.parseDateTime("2026-13-01").isEmpty());
        assertTrue(ImportValues.parseDateTime("abc").isEmpty());
        assertTrue(ImportValues.parseDateTime("").isEmpty());
    }

    @Test
    void parsesAmountsToCentsAndKeepsSign() {
        assertEquals(123450L, ImportValues.parseAmountCent("¥1,234.50").orElseThrow());
        assertEquals(1250L, ImportValues.parseAmountCent("￥12.5").orElseThrow());
        assertEquals(-500L, ImportValues.parseAmountCent("-5.00").orElseThrow());
        assertEquals(100L, ImportValues.parseAmountCent("1").orElseThrow());
        assertTrue(ImportValues.parseAmountCent("1.234").isEmpty());
        assertTrue(ImportValues.parseAmountCent("abc").isEmpty());
        assertTrue(ImportValues.parseAmountCent("").isEmpty());
    }

    @Test
    void parsesIncomeExpenseAndNeutralTypes() {
        assertEquals(BillType.INCOME, ImportValues.parseType("收入"));
        assertEquals(BillType.EXPENSE, ImportValues.parseType("支出"));
        assertNull(ImportValues.parseType("不计收支"));
        assertTrue(ImportValues.isNeutralType("不计收支"));
        assertTrue(ImportValues.isNeutralType("中性交易"));
        assertFalse(ImportValues.isNeutralType("支出"));
    }

    @Test
    void mapsPaymentMethodKeywords() {
        assertEquals(PaymentMethod.WECHAT, ImportValues.parsePaymentMethod("微信零钱"));
        assertEquals(PaymentMethod.ALIPAY, ImportValues.parsePaymentMethod("支付宝余额"));
        assertEquals(PaymentMethod.ALIPAY, ImportValues.parsePaymentMethod("花呗"));
        assertEquals(PaymentMethod.BANK_CARD, ImportValues.parsePaymentMethod("招商银行储蓄卡"));
        assertEquals(PaymentMethod.CASH, ImportValues.parsePaymentMethod("现金"));
        assertEquals(PaymentMethod.OTHER, ImportValues.parsePaymentMethod("其他"));
        assertNull(ImportValues.parsePaymentMethod(""));
    }
}
