package com.starflow.application.query;

import java.util.List;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.DateRange;

/**
 * 账单明细与图表共用的查询入口。所有区域必须使用同一份筛选结果，避免各自聚合。
 */
public interface QueryService {

    /**
     * @param snapshot      已提交的只读快照，调用方负责提供最新 revision
     * @param query         公共筛选，不能为 null；无筛选时传 {@link BillQuery#none()}
     * @param range         日期范围，可为 null 表示不限制；页面必须显式传入当前周期，不能用 null 代表默认周期
     * @param temporaryType 图表选区带来的临时类型，可为 null；与 query 的类型取交集
     * @return 按发生时间降序、创建时间降序、ID 升序排列的列表；无匹配时为空列表
     */
    List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range,
                         BillType temporaryType);
}
