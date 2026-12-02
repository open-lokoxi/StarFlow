package com.starflow.application.statistics;

import java.time.LocalDate;

import com.starflow.domain.model.AppSnapshot;

public interface StatisticsService {
    StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context, LocalDate today);

    EntryOverviewView calculateEntryOverview(AppSnapshot snapshot, LocalDate today, int recentLimit);
}
