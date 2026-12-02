package com.starflow.infrastructure.importer;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.starflow.application.importing.ImportColumnMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvHeaderDetectorTest {
    @Test
    void skipsWechatPreambleBeforeHeader() {
        List<List<String>> records = List.of(
                List.of("微信支付账单明细", "", "", "", "", "", "", "", "", ""),
                List.of("微信昵称：[测试用户]", "", "", "", "", "", "", "", "", ""),
                List.of("起始时间：[2026-11-01 00:00:00] 终止时间：[2026-11-30 23:59:59]",
                        "", "", "", "", "", "", "", "", ""),
                List.of("", "", "", "", "", "", "", "", "", ""),
                List.of("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)",
                        "支付方式", "当前状态", "交易分类", "备注"),
                List.of("2026-11-18 12:10:00", "商户消费", "校园餐厅", "午餐", "支出", "12.50",
                        "微信零钱", "支付成功", "餐饮", ""));

        CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);

        assertEquals(4, header.headerIndex());
        assertEquals(List.of("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)",
                "支付方式", "当前状态", "交易分类", "备注"), header.headers());
        ImportColumnMapping mapping = header.mapping();
        assertEquals("交易时间", mapping.dateCol());
        assertEquals("金额(元)", mapping.amountCol());
        assertEquals("收/支", mapping.typeCol());
        assertEquals("商品", mapping.purposeCol());
        assertEquals("交易分类", mapping.categoryCol());
        assertEquals("支付方式", mapping.paymentCol());
        assertEquals("备注", mapping.noteCol());
        assertTrue(mapping.hasAllRequiredColumns());
        assertTrue(header.flags().get("date"));
        assertFalse(header.flags().get("tag"));
    }

    @Test
    void detectsAlipayStyleHeaders() {
        List<List<String>> records = List.of(
                List.of("支付宝交易记录明细查询", "", "", "", "", "", "", ""),
                List.of("交易时间", "交易分类", "交易对方", "商品说明", "收/支", "金额",
                        "收/付款方式", "备注"));

        CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);

        assertEquals(1, header.headerIndex());
        assertEquals("交易分类", header.mapping().categoryCol());
        assertEquals("商品说明", header.mapping().purposeCol());
        assertEquals("收/付款方式", header.mapping().paymentCol());
        assertEquals("金额", header.mapping().amountCol());
    }

    @Test
    void prefersIncomeExpenseColumnOverTransactionType() {
        List<List<String>> records = List.of(
                List.of("交易时间", "交易类型", "金额", "收/支", "备注"),
                List.of("2026-11-18 12:10:00", "商户消费", "12.50", "支出", ""));

        CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);

        assertEquals("收/支", header.mapping().typeCol());
    }

    @Test
    void fallsBackToFirstRecordWhenNoHeaderMatches() {
        List<List<String>> records = List.of(
                List.of("alpha", "beta"),
                List.of("1", "2"));

        CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);

        assertEquals(0, header.headerIndex());
        assertFalse(header.mapping().hasAllRequiredColumns());
        assertEquals(Boolean.FALSE, header.flags().get("date"));
    }

    @Test
    void normalizesFullWidthPunctuationAndSpaces() {
        List<List<String>> records = List.of(
                List.of("交易时间 ", "金额（元）", "收／支", "商品说明"));

        CsvHeaderDetector.DetectedHeader header = CsvHeaderDetector.detect(records);

        assertEquals("金额（元）", header.mapping().amountCol());
        assertEquals("收／支", header.mapping().typeCol());
        assertTrue(header.mapping().hasAllRequiredColumns());
    }
}
