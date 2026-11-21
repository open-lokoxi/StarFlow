package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.application.query.BillQuery;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;

/**
 * 一次统计计算的完整输入：模式、锚点、日历指标、公共筛选和唯一选区。
 * selection 传 null 时按无选区处理，方便页面初始化；其余字段必须显式提供。
 */
public record StatisticsContext(
        ViewMode mode,
        LocalDate anchorDate,
        CalendarMetric metric,
        BillQuery query,
        SelectionState selection) {

    public StatisticsContext {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(anchorDate, "anchorDate");
        Objects.requireNonNull(metric, "metric");
        Objects.requireNonNull(query, "query");
        if (selection == null) {
            selection = new SelectionState.None();
        }
    }

    /**
     * 首屏默认：月模式、日历支出指标、无筛选、无图表选区。
     */
    public static StatisticsContext defaults(LocalDate anchorDate) {
        return new StatisticsContext(ViewMode.MONTH, anchorDate, CalendarMetric.EXPENSE,
                BillQuery.none(), new SelectionState.None());
    }
}
