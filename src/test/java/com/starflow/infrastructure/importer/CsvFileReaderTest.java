package com.starflow.infrastructure.importer;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvFileReaderTest {
    @TempDir
    Path tempDir;

    @Test
    void decodesUtf8BomAndDropsBom() throws Exception {
        Path file = tempDir.resolve("bom.csv");
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = "日期,金额\n2026-11-18,12.50\n".getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(body, 0, bytes, bom.length, body.length);
        Files.write(file, bytes);

        List<List<String>> records = CsvFileReader.readRecords(file);

        assertEquals("日期", records.get(0).get(0));
        assertEquals(2, records.size());
    }

    @Test
    void decodesGbkExport() throws Exception {
        String content = "交易时间,商品,金额(元)\n2026-11-18,校园午餐,12.50\n";
        Path file = tempDir.resolve("gbk.csv");
        Files.write(file, content.getBytes(Charset.forName("GBK")));

        List<List<String>> records = CsvFileReader.readRecords(file);

        assertEquals("交易时间", records.get(0).get(0));
        assertEquals("校园午餐", records.get(1).get(1));
    }

    @Test
    void keepsQuotedCommasAndNewlinesInsideOneRecord() throws Exception {
        Path file = tempDir.resolve("quoted.csv");
        Files.writeString(file, "a,b\n\"x,y\",\"第一行\n第二行\"\n", StandardCharsets.UTF_8);

        List<List<String>> records = CsvFileReader.readRecords(file);

        assertEquals(2, records.size());
        assertEquals("x,y", records.get(1).get(0));
        assertEquals("第一行\n第二行", records.get(1).get(1));
    }

    @Test
    void keepsEmptyTrailingRecordsSoRowNumbersStayStable() throws Exception {
        Path file = tempDir.resolve("blank.csv");
        Files.writeString(file, "a,b\n\n1,2\n", StandardCharsets.UTF_8);

        List<List<String>> records = CsvFileReader.readRecords(file);

        assertEquals(3, records.size());
        assertTrue(CsvHeaderDetector.isBlank(records.get(1)));
        assertEquals("1", records.get(2).get(0));
    }

    @Test
    void handlesCrLfLineEndings() throws Exception {
        Path file = tempDir.resolve("crlf.csv");
        Files.writeString(file, "a,b\r\n1,2\r\n", StandardCharsets.UTF_8);

        List<List<String>> records = CsvFileReader.readRecords(file);

        assertEquals(2, records.size());
        assertEquals("1", records.get(1).get(0));
    }
}
