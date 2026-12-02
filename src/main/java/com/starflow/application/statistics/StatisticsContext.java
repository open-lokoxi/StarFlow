package com.starflow.application.statistics;

import java.time.LocalDate;
import java.util.Objects;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.statistics.DateRange;

public record StatisticsContext(
        DateRange outerRange,
        ViewMode granularityOverride,
        LocalDate anchorDate,
        BillQuery query,
        SelectionState selection,
        BillSortKey sortKey) {
    public StatisticsContext {
        Objects.requireNonNull(anchorDate, "anchorDate");
        Objects.requireNonNull(query, "query");
        selection = selection == null ? SelectionState.none() : selection;
        sortKey = sortKey == null ? BillSortKey.OCCURRED_DESC : sortKey;
    }
}
