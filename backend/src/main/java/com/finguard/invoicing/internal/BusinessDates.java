package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

final class BusinessDates {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int FIRST_YEAR = 2000;
    private static final int LAST_YEAR = 2099;

    private BusinessDates() {
    }

    static LocalDate today(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), INDIA);
    }

    /** Catches typing mistakes such as the year 0206. */
    static void check(String field, LocalDate date) {
        if (date.getYear() < FIRST_YEAR || date.getYear() > LAST_YEAR) {
            throw ApiException.invalidField(field, "Check the year of this date.");
        }
    }
}
