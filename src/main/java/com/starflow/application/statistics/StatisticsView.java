package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.starflow.application.query.BillView;
import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.statistics.BucketTotal;
import com.starflow.domain.statistics.DailyTotal;
import com.starflow.domain.statistics.DateRange;
import com.starflow.domain.statistics.DayHighlight;

/**
 * 一次统计计算的输出。柱图、日历、摘要和明细列表共享同一份筛选结果与快照，
 * 页面不能再各自聚合另一套金额。
 *
 * <p>summary 只受公共筛选和当前周期影响，不随图表选区缩小；
 * list 才受选区范围与临时类型影响。日历始终覆盖锚点所在自然年。
 */
public record StatisticsView(
        ViewMode mode,
        LocalDate anchorDate,
        CalendarMetric metric,
        DateRange periodRange,
        DateRange calendarRange,
        long incomeCent,
        long expenseCent,
        long balanceCent,
        List<BucketTotal> buckets,
        List<DailyTotal> calendarDays,
        long calendarMaxCent,
        DateRange selectedRange,
        BillType selectedTemporaryType,
        List<BillView> list,
        DayHighlight dayHighlight) {

    public StatisticsView {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(anchorDate, "anchorDate");
        Objects.requireNonNull(metric, "metric");
        Objects.requireNonNull(periodRange, "periodRange");
        Objects.requireNonNull(calendarRange, "calendarRange");
        Objects.requireNonNull(selectedRange, "selectedRange");
        if (incomeCent < 0 || expenseCent < 0) {
            throw new DomainValidationException("incomeCent", "统计的收入和支出不能为负数。");
        }
        if (balanceCent != incomeCent - expenseCent) {
            throw new DomainValidationException("balanceCent", "结余必须等于收入减支出。");
        }
        if (calendarMaxCent < 0) {
            throw new DomainValidationException("calendarMaxCent", "日历最大日值不能为负数。");
        }
        buckets = immutableCopy(buckets, "buckets");
        calendarDays = immutableCopy(calendarDays, "calendarDays");
        list = immutableCopy(list, "list");
        if (calendarDays.size() != calendarRange.dayCount()) {
            throw new DomainValidationException("calendarDays", "日历天数必须与日历范围一致。");
        }
        long coveredDays = 0;
        for (BucketTotal total : buckets) {
            coveredDays += total.bucket().range().dayCount();
        }
        if (coveredDays != periodRange.dayCount()) {
            throw new DomainValidationException("buckets", "柱桶必须恰好覆盖整个周期范围。");
        }
        if (!periodRange.contains(selectedRange.startInclusive())) {
            throw new DomainValidationException("selectedRange", "选区范围必须位于当前周期内。");
        }
        if (dayHighlight != null && !dayHighlight.date().equals(selectedRange.startInclusive())) {
            throw new DomainValidationException("dayHighlight", "日占比日期必须与选区开始日一致。");
        }
    }

    /**
     * 只有选中某一天时才存在日占比高亮。
     */
    public Optional<DayHighlight> highlight() {
        return Optional.ofNullable(dayHighlight);
    }

    private static <T> List<T> immutableCopy(List<T> values, String field) {
        Objects.requireNonNull(values, field);
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new DomainValidationException(field, field + " 不能包含 null。");
        }
        return List.copyOf(values);
    }
}
