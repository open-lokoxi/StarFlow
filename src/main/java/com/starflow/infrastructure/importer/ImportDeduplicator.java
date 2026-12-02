package com.starflow.infrastructure.importer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;

/**
 * 导入去重：结构化指纹与候选索引。
 *
 * <p>指纹按冻结契约 §5.6 计算：{@code date(yyyy-MM-dd)|time(HH:mm 或空)|type|amountCent|normalizedPurpose}
 * 的 SHA-256 小写十六进制。除精确指纹外，索引还按“日期 + 类型 + 金额 + 规范化用途”兜底比较日期级记录：
 * date-only 导入与带时分秒的账单互为候选，避免“00:00 与 12:10 不同”导致明显重复漏报。
 *
 * <p>同额同用途可能是真实两笔，因此这里只返回“疑似重复”，是否保留由用户在预览页决定。
 */
public final class ImportDeduplicator {
    public static final String LEDGER_DUPLICATE_SOURCE = "与账本已有记录疑似重复";
    public static final String FILE_DUPLICATE_SOURCE = "与本文件前序行疑似重复";

    private static final DateTimeFormatter KEY_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final char SEPARATOR = '|';

    private ImportDeduplicator() {
    }

    public static String normalizePurpose(String purpose) {
        return purpose == null ? "" : purpose.strip().toLowerCase(Locale.ROOT);
    }

    public static String dedupKey(LocalDate date, LocalTime time, BillType type, long amountCent,
                                  String purpose) {
        String raw = date + String.valueOf(SEPARATOR)
                + (time == null ? "" : KEY_TIME.format(time)) + SEPARATOR
                + type.name() + SEPARATOR
                + amountCent + SEPARATOR
                + normalizePurpose(purpose);
        return sha256(raw);
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256。", exception);
        }
    }

    /**
     * 疑似重复索引。账本与文件内前序行共用同一套比较规则，调用方分别构造实例。
     */
    public static final class Index {
        private final Set<String> keys = new HashSet<>();
        private final Map<String, Set<String>> byDateKey = new HashMap<>();

        public static Index fromLedger(AppSnapshot snapshot) {
            Index index = new Index();
            for (Bill bill : snapshot.data().bills()) {
                LocalTime time = bill.timePrecision() == TimePrecision.DATE
                        ? null : bill.occurredAt().toLocalTime();
                index.add(bill.occurredAt().toLocalDate(), time, bill.type(), bill.amountCent(),
                        bill.merchantOrPurpose());
            }
            return index;
        }

        public static Index empty() {
            return new Index();
        }

        public void add(LocalDate date, LocalTime time, BillType type, long amountCent, String purpose) {
            keys.add(dedupKey(date, time, type, amountCent, purpose));
            byDateKey.computeIfAbsent(dateKey(date, type, amountCent, purpose), key -> new HashSet<>())
                    .add(time == null ? "" : KEY_TIME.format(time));
        }

        /** 命中精确指纹，或命中午夜兜底（任一侧无时间）的日期级候选。 */
        public boolean matches(LocalDate date, LocalTime time, BillType type, long amountCent,
                               String purpose) {
            if (keys.contains(dedupKey(date, time, type, amountCent, purpose))) {
                return true;
            }
            Set<String> times = byDateKey.get(dateKey(date, type, amountCent, purpose));
            if (times == null) {
                return false;
            }
            if (time == null) {
                return true;
            }
            return times.contains("");
        }

        private static String dateKey(LocalDate date, BillType type, long amountCent, String purpose) {
            return date + String.valueOf(SEPARATOR) + type.name() + SEPARATOR + amountCent + SEPARATOR
                    + normalizePurpose(purpose);
        }
    }
}
