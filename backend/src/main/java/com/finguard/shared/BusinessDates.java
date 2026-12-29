package com.finguard.shared;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Dates as a business in India sees them. */
public final class BusinessDates {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int FIRST_YEAR = 2000;
    private static final int LAST_YEAR = 2099;

    /** The last date that {@link #check} accepts. */
    public static final LocalDate LAST_DAY = LocalDate.of(LAST_YEAR, 12, 31);

    private BusinessDates() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), INDIA);
    }

    /** Midnight in India, when the day begins. */
    public static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(INDIA).toInstant();
    }

    /** Catches typing mistakes such as the year 0206. */
    public static void check(String field, LocalDate date) {
        if (date.getYear() < FIRST_YEAR || date.getYear() > LAST_YEAR) {
            throw ApiException.invalidField(field, "Check the year of this date.");
        }
    }
}
