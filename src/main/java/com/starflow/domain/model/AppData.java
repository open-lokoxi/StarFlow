package com.starflow.domain.model;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.starflow.domain.DomainValidationException;

import static com.starflow.domain.validation.DomainChecks.requireNonNull;

public record AppData(
        int schemaVersion,
        LocalDateTime savedAt,
        List<Bill> bills,
        List<Category> categories,
        List<Tag> tags,
        List<ImportBatch> importBatches,
        Settings settings) {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    public AppData {
        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw new DomainValidationException("schemaVersion", "暂不支持该账本结构版本。");
        }
        requireNonNull(savedAt, "savedAt");
        bills = immutableList(bills, "bills");
        categories = immutableList(categories, "categories");
        tags = immutableList(tags, "tags");
        importBatches = immutableList(importBatches, "importBatches");
        requireNonNull(settings, "settings");
        validateUniqueNames(categories.stream().map(Category::name).toList(), "categories");
        validateUniqueNames(tags.stream().map(Tag::name).toList(), "tags");
    }

    private static void validateUniqueNames(List<String> names, String field) {
        Set<String> seen = new HashSet<>();
        for (String name : names) {
            String key = name.toLowerCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new DomainValidationException("name", field + " 中名称不能重复：" + name);
            }
        }
    }

    private static <T> List<T> immutableList(List<T> values, String field) {
        if (values == null) {
            throw new DomainValidationException(field, field + " 不能为空。");
        }
        for (T value : values) {
            if (value == null) {
                throw new DomainValidationException(field, field + " 不能包含 null。");
            }
        }
        return List.copyOf(values);
    }
}
