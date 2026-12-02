package com.starflow.ui.component.statistics;

import java.time.LocalDate;

import com.starflow.domain.enums.CalendarMetric;

public interface AnnualHeatmapListener {
    void onDayClicked(LocalDate date);

    void onMetricSelected(CalendarMetric metric);
}
