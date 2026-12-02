package com.starflow.ui.bills;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.starflow.application.query.BillQuery;
import com.starflow.application.query.BillSortKey;
import com.starflow.application.statistics.SelectionState;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.statistics.DateRange;

public record BillsPageState(
        DateRange outerRange,
        ViewMode granularityOverride,
        LocalDate anchorDate,
        BillQuery query,
        BillSortKey sortKey,
        SelectionState selection,
        int scrollPosition,
        UUID selectedBillId) {
    public BillsPageState {
        Objects.requireNonNull(anchorDate, "anchorDate");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(sortKey, "sortKey");
        selection = selection == null ? SelectionState.none() : selection;
    }

    public BillsPageState withSelection(SelectionState next) {
        return new BillsPageState(outerRange, granularityOverride, anchorDate, query, sortKey,
                next, scrollPosition, selectedBillId);
    }

    public BillsPageState withQuery(BillQuery next) {
        return new BillsPageState(outerRange, granularityOverride, anchorDate, next, sortKey,
                SelectionState.none(), scrollPosition, selectedBillId);
    }
}
