package com.starflow.infrastructure.importer;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * 读取 CSV 文本并按记录拆分。只负责编码与 CSV 语法，不解释平台列语义。
 *
 * <p>编码顺序：UTF-8 BOM（去掉 BOM）→ 严格 UTF-8 → GBK（兼容微信/支付宝在 Windows 导出的账单）。
 * 引号内的逗号与换行由 Commons CSV 处理，不会切成两条业务行。
 */
public final class CsvFileReader {
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final Charset GBK = Charset.forName("GBK");

    private CsvFileReader() {
    }

    /** 读取文件并返回全部 CSV 记录；空文件返回空列表。 */
    public static List<List<String>> readRecords(Path path) throws IOException {
        return parse(decode(Files.readAllBytes(path)));
    }

    static String decode(byte[] bytes) {
        int offset = startsWithBom(bytes) ? UTF8_BOM.length : 0;
        ByteBuffer buffer = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(buffer)
                    .toString();
        } catch (CharacterCodingException exception) {
            return new String(bytes, offset, bytes.length - offset, GBK);
        }
    }

    static List<List<String>> parse(String text) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setIgnoreEmptyLines(false)
                .get();
        List<List<String>> records = new ArrayList<>();
        try (CSVParser parser = format.parse(new StringReader(text))) {
            for (CSVRecord record : parser) {
                List<String> cells = new ArrayList<>(record.size());
                for (int index = 0; index < record.size(); index++) {
                    cells.add(record.get(index));
                }
                records.add(cells);
            }
        }
        return records;
    }

    private static boolean startsWithBom(byte[] bytes) {
        if (bytes.length < UTF8_BOM.length) {
            return false;
        }
        for (int index = 0; index < UTF8_BOM.length; index++) {
            if (bytes[index] != UTF8_BOM[index]) {
                return false;
            }
        }
        return true;
    }
}
