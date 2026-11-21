package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.statistics.DateRange;

/**
 * 统计页唯一生效的图表选区。三种状态互斥：无选区、选中一根柱（可带临时类型）、
 * 选中一天。页面不能同时保存多个选区再靠布尔值判断优先级。
 */
public sealed interface SelectionState {

    static SelectionState none() {
        return new None();
    }

    static SelectionState period(DateRange range, BillType temporaryType) {
        return new Period(range, temporaryType);
    }

    static SelectionState day(LocalDate date) {
        return new Day(date);
    }

    /**
     * 没有图表选区，列表范围回落到当前周期。
     */
    record None() implements SelectionState {
    }

    /**
     * 选中一根周期柱。temporaryType 为 null 表示不额外限制收支类型。
     */
    record Period(DateRange range, BillType temporaryType) implements SelectionState {

        public Period {
            Objects.requireNonNull(range, "range");
        }
    }

    /**
     * 选中一个自然日，列表只显示当天。
     */
    record Day(LocalDate date) implements SelectionState {

        public Day {
            Objects.requireNonNull(date, "date");
        }
    }
}
