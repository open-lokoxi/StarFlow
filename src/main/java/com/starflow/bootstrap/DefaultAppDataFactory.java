package com.starflow.bootstrap;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;

public final class DefaultAppDataFactory {
    private static final String CATEGORY_ID_PREFIX = "10000000-0000-4000-8000-0000000000";
    private static final String[] EXPENSE_NAMES = {"餐饮", "交通", "购物", "学习", "娱乐", "其他支出"};
    private static final String[] EXPENSE_ICONS = {"utensils", "bus", "bag", "book", "gamepad", "ellipsis"};
    private static final String[] EXPENSE_COLORS = {
            "#B97559", "#5B7C99", "#A77A9E", "#65846A", "#8A7D4F", "#777777"};
    private static final String[] INCOME_NAMES = {"工资", "生活费", "其他收入"};
    private static final String[] INCOME_ICONS = {"wallet", "home", "ellipsis"};
    private static final String[] INCOME_COLORS = {"#4D8061", "#6B8E6A", "#777777"};

    private static final UUID DEFAULT_CATEGORY_ID = UUID.fromString(CATEGORY_ID_PREFIX + "09");

    private DefaultAppDataFactory() {
    }

    public static AppData create(Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("clock 不能为空。");
        }
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        List<Category> categories = new ArrayList<>();
        addCategories(categories, EXPENSE_NAMES, EXPENSE_ICONS, EXPENSE_COLORS,
                CategoryScope.EXPENSE, 0, now);
        addCategories(categories, INCOME_NAMES, INCOME_ICONS, INCOME_COLORS,
                CategoryScope.INCOME, EXPENSE_NAMES.length, now);
        categories.add(new Category(DEFAULT_CATEGORY_ID, "默认分类",
                CategoryScope.BOTH, "inbox", "#777777", true, true, now, now));
        return new AppData(AppData.CURRENT_SCHEMA_VERSION, now, List.of(), List.copyOf(categories),
                List.of(), List.of(), Settings.defaults(now.toLocalDate(), DEFAULT_CATEGORY_ID));
    }

    private static void addCategories(List<Category> target, String[] names, String[] icons,
                                      String[] colors, CategoryScope scope, int offset,
                                      LocalDateTime now) {
        for (int index = 0; index < names.length; index++) {
            target.add(new Category(defaultId(offset + index), names[index], scope, icons[index],
                    colors[index], true, true, now, now));
        }
    }

    private static UUID defaultId(int index) {
        return UUID.fromString(CATEGORY_ID_PREFIX + "%02d".formatted(index));
    }
}
