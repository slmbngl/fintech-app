package com.fintransfer.enums;

/** Grouping granularity of periodic reports. The SQL unit is a trusted constant, never user input. */
public enum ReportPeriod {
    DAILY("day"),
    WEEKLY("week"),
    MONTHLY("month");

    private final String sqlUnit;

    ReportPeriod(String sqlUnit) {
        this.sqlUnit = sqlUnit;
    }

    public String sqlUnit() {
        return sqlUnit;
    }
}
