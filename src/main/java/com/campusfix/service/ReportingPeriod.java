package com.campusfix.service;

import java.time.LocalDate;

/** Creation-date window for the administrator's statistics and summary exports. */
public enum ReportingPeriod {
    ALL_TIME("All time", 0),
    LAST_7_DAYS("Last 7 days", 7),
    LAST_30_DAYS("Last 30 days", 30),
    LAST_90_DAYS("Last 90 days", 90);

    private final String label;
    private final int days;

    ReportingPeriod(String label, int days) {
        this.label = label;
        this.days = days;
    }

    ComplaintFilter creationFilter(LocalDate today) {
        if (this == ALL_TIME) return ComplaintFilter.none();
        return new ComplaintFilter(null, null, null, today.minusDays(days - 1), today, null, null, null);
    }

    @Override
    public String toString() {
        return label;
    }
}
