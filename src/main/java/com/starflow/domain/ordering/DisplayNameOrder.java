package com.starflow.domain.ordering;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * 分类和标签的统一展示顺序：中文名称优先排序，名称相同时按 UUID 稳定排序。
 */
public final class DisplayNameOrder {

    private static final Collator CHINESE_COLLATOR = createCollator();

    private DisplayNameOrder() {
    }

    public static <T> Comparator<T> comparator(Function<T, String> name,
                                                Function<T, UUID> id) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(id, "id");
        return Comparator
                .comparing(name, CHINESE_COLLATOR)
                .thenComparing(id, Comparator.nullsFirst(UUID::compareTo));
    }

    private static Collator createCollator() {
        Collator collator = Collator.getInstance(Locale.CHINA);
        collator.setStrength(Collator.SECONDARY);
        collator.setDecomposition(Collator.CANONICAL_DECOMPOSITION);
        return collator;
    }
}
