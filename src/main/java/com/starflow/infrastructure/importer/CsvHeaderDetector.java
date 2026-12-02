package com.starflow.infrastructure.importer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.starflow.application.importing.ImportColumnMapping;

/**
 * 识别 CSV 表头行并给出列映射建议。
 *
 * <p>微信/支付宝账单在正文表头前有数行元数据说明（平台名、导出时间等），因此不能默认首行是表头：
 * 逐行按列名别名打分，优先选择同时命中日期、金额、收支类型三列的记录；命中失败时返回匹配最多的一行，
 * 由用户在导入第 2 阶段人工确认。列名比较忽略首尾空白、空白字符与全角括号差异。
 */
public final class CsvHeaderDetector {
    /** 最多只检查前 40 行，避免异常文件把说明行当成表头。 */
    private static final int MAX_HEADER_SCAN = 40;

    private static final List<ColumnSpec> REQUIRED_COLUMNS = List.of(
            new ColumnSpec("date", List.of("交易时间", "交易日期", "发生时间", "创建时间", "时间", "日期")),
            new ColumnSpec("amount", List.of("金额(元)", "交易金额", "发生金额", "金额")),
            new ColumnSpec("type", List.of("收/支", "收／支", "收支", "收支类型", "类型")));

    private static final List<ColumnSpec> OPTIONAL_COLUMNS = List.of(
            new ColumnSpec("purpose", List.of("商品说明", "商品", "交易对方", "用途", "交易说明", "商户名称")),
            new ColumnSpec("category", List.of("交易分类", "分类", "类别")),
            new ColumnSpec("payment", List.of("收/付款方式", "支付方式", "付款方式")),
            new ColumnSpec("note", List.of("备注", "说明")),
            new ColumnSpec("tag", List.of("标签")));

    private CsvHeaderDetector() {
    }

    public record DetectedHeader(
            int headerIndex,
            List<String> headers,
            ImportColumnMapping mapping,
            Map<String, Boolean> flags) {
        public DetectedHeader {
            headers = List.copyOf(headers);
            flags = Map.copyOf(flags);
        }
    }

    public static DetectedHeader detect(List<List<String>> records) {
        int limit = Math.min(records.size(), MAX_HEADER_SCAN);
        DetectedHeader best = null;
        int bestScore = -1;
        for (int index = 0; index < limit; index++) {
            List<String> row = records.get(index);
            if (isBlank(row)) {
                continue;
            }
            Scanned scanned = scan(row);
            DetectedHeader candidate = toHeader(index, row, scanned);
            if (scanned.requiredComplete()) {
                return candidate;
            }
            if (scanned.score() > bestScore) {
                bestScore = scanned.score();
                best = candidate;
            }
        }
        if (best != null) {
            return best;
        }
        for (int index = 0; index < records.size(); index++) {
            if (!isBlank(records.get(index))) {
                return new DetectedHeader(index, trimmed(records.get(index)), emptyMapping(), emptyFlags());
            }
        }
        return new DetectedHeader(0, List.of(), emptyMapping(), emptyFlags());
    }

    public static boolean isBlank(List<String> row) {
        for (String cell : row) {
            if (cell != null && !cell.isBlank()) {
                return false;
            }
        }
        return true;
    }

    static String normalizeHeader(String header) {
        if (header == null) {
            return "";
        }
        return header.strip()
                .replace('（', '(')
                .replace('）', ')')
                .replace('／', '/')
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    private static Scanned scan(List<String> row) {
        boolean[] used = new boolean[row.size()];
        Map<String, String> columns = new LinkedHashMap<>();
        int score = 0;
        for (ColumnSpec spec : REQUIRED_COLUMNS) {
            int index = findColumn(row, used, spec);
            if (index >= 0) {
                used[index] = true;
                columns.put(spec.name(), row.get(index).strip());
                score += 2;
            }
        }
        for (ColumnSpec spec : OPTIONAL_COLUMNS) {
            int index = findColumn(row, used, spec);
            if (index >= 0) {
                used[index] = true;
                columns.put(spec.name(), row.get(index).strip());
                score += 1;
            }
        }
        boolean complete = columns.containsKey("date") && columns.containsKey("amount")
                && columns.containsKey("type");
        return new Scanned(columns, score, complete);
    }

    private static int findColumn(List<String> row, boolean[] used, ColumnSpec spec) {
        for (String alias : spec.aliases()) {
            for (int index = 0; index < row.size(); index++) {
                if (!used[index] && normalizeHeader(row.get(index)).equals(alias)) {
                    return index;
                }
            }
        }
        for (String alias : spec.aliases()) {
            if (alias.length() < 2 || !allowsFuzzyMatch(spec.name())) {
                continue;
            }
            for (int index = 0; index < row.size(); index++) {
                if (!used[index] && normalizeHeader(row.get(index)).startsWith(alias)) {
                    return index;
                }
            }
        }
        for (String alias : spec.aliases()) {
            if (alias.length() < 3 || !allowsFuzzyMatch(spec.name())) {
                continue;
            }
            for (int index = 0; index < row.size(); index++) {
                if (!used[index] && normalizeHeader(row.get(index)).contains(alias)) {
                    return index;
                }
            }
        }
        return -1;
    }

    /**
     * “类型”“时间”“日期”这类泛化列名不参与包含匹配，避免把“交易类型”当成“收/支”、
     * 把“创建时间”当成“交易时间”。
     */
    private static boolean allowsFuzzyMatch(String columnName) {
        return !"type".equals(columnName);
    }

    private static DetectedHeader toHeader(int index, List<String> row, Scanned scanned) {
        Map<String, String> columns = scanned.columns();
        ImportColumnMapping mapping = new ImportColumnMapping(
                columns.get("date"),
                columns.get("amount"),
                columns.get("type"),
                columns.get("purpose"),
                columns.get("category"),
                columns.get("payment"),
                columns.get("note"),
                columns.get("tag"));
        Map<String, Boolean> flags = new LinkedHashMap<>();
        for (String key : List.of("date", "amount", "type", "purpose", "category", "payment", "note", "tag")) {
            flags.put(key, columns.containsKey(key));
        }
        return new DetectedHeader(index, trimmed(row), mapping, flags);
    }

    private static ImportColumnMapping emptyMapping() {
        return new ImportColumnMapping(null, null, null, null, null, null, null, null);
    }

    private static Map<String, Boolean> emptyFlags() {
        Map<String, Boolean> flags = new LinkedHashMap<>();
        for (String key : List.of("date", "amount", "type", "purpose", "category", "payment", "note", "tag")) {
            flags.put(key, false);
        }
        return flags;
    }

    private static List<String> trimmed(List<String> row) {
        List<String> values = new ArrayList<>(row.size());
        for (String cell : row) {
            values.add(cell == null ? "" : cell.strip());
        }
        return values;
    }

    private record ColumnSpec(String name, List<String> aliases) {
    }

    private record Scanned(Map<String, String> columns, int score, boolean requiredComplete) {
    }
}
