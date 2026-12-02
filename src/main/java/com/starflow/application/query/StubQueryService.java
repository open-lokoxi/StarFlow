package com.starflow.application.query;

import java.util.List;
import java.util.Objects;

import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.DateRange;

/** G1 编译与装配占位；G2 由正式查询实现替换。 */
public final class StubQueryService implements QueryService {
    @Override
    public List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range,
                                BillSortKey sortKey) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(sortKey, "sortKey");
        return List.of();
    }

    @Override
    public List<ImportBatchSummaryView> listImportBatches(AppSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        return List.of();
    }
}
