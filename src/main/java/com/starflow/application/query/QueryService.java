package com.starflow.application.query;

import java.util.List;

import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.statistics.DateRange;

public interface QueryService {
    List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range, BillSortKey sortKey);

    List<ImportBatchSummaryView> listImportBatches(AppSnapshot snapshot);
}
