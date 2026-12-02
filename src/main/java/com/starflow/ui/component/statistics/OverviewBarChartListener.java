package com.starflow.ui.component.statistics;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.statistics.PeriodBucket;

public interface OverviewBarChartListener {
    void onBarClicked(PeriodBucket bucket, BillType barType);

    void onGranularitySelected(ViewMode mode);

    void onAutoGranularityRequested();

    void onStepPeriod(int delta);

    void onClearSelectionRequested();
}
