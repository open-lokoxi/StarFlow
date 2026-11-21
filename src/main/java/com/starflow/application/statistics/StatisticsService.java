package com.starflow.application.statistics;

import com.starflow.domain.model.AppSnapshot;

/**
 * 统计计算的唯一入口。一次调用生成一份 {@link StatisticsView}，
 * 同时交给柱图、日历和列表，避免三个区域读取不同 revision。
 */
public interface StatisticsService {

    /**
     * @param snapshot 已提交的只读快照
     * @param context  模式、锚点、日历指标、公共筛选与唯一选区
     * @return 与快照口径一致、列表不可变的统计视图
     */
    StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context);
}
