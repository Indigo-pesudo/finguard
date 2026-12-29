package com.finguard.expenses.internal;

/** At least a month apart, so a recurring expense is due at most once in any month. */
enum Frequency {

    MONTHLY(1),
    QUARTERLY(3),
    YEARLY(12);

    private final int months;

    Frequency(int months) {
        this.months = months;
    }

    int months() {
        return months;
    }
}
