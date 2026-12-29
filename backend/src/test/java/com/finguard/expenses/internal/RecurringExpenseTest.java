package com.finguard.expenses.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecurringExpenseTest {

    @Test
    void theThirtyFirstBecomesTheLastDayOfAShorterMonthAndComesBack() {
        assertThat(dates(schedule(Frequency.MONTHLY, "2027-01-31", null), "2027-01-01", 4))
                .containsExactly("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30");
        assertThat(dates(schedule(Frequency.YEARLY, "2028-02-29", null), "2028-01-01", 3))
                .containsExactly("2028-02-29", "2029-02-28", "2030-02-28");
        assertThat(dates(schedule(Frequency.QUARTERLY, "2026-11-30", null), "2026-11-01", 3))
                .containsExactly("2026-11-30", "2027-02-28", "2027-05-30");
    }

    @Test
    void theNextDateIsTodayOrLater() {
        var rent = schedule(Frequency.MONTHLY, "2026-12-05", null);
        assertThat(next(rent, "2026-12-05")).isEqualTo("2026-12-05");
        assertThat(next(rent, "2026-12-06")).isEqualTo("2027-01-05");
    }

    @Test
    void nothingIsDueAfterTheEnd() {
        var rent = schedule(Frequency.MONTHLY, "2026-12-05", "2027-01-05");
        assertThat(next(rent, "2027-01-05")).isEqualTo("2027-01-05");
        assertThat(next(rent, "2027-01-06")).isNull();
        // An end before the first date cancels it.
        assertThat(next(schedule(Frequency.MONTHLY, "2026-12-05", "2026-12-04"), "2026-01-01")).isNull();
        // The search always ends.
        assertThat(next(schedule(Frequency.MONTHLY, "2099-12-05", null), "2099-12-06")).isNull();
    }

    @Test
    void aBillCanOnlyBeForAMonthInWhichItIsDue() {
        var insurance = schedule(Frequency.QUARTERLY, "2026-12-31", "2027-06-29");
        assertThat(insurance.canHaveBillFor(YearMonth.of(2026, 12))).isTrue();
        assertThat(insurance.canHaveBillFor(YearMonth.of(2027, 1))).isFalse();
        assertThat(insurance.canHaveBillFor(YearMonth.of(2027, 3))).isTrue();
        // Due on 30 June, one day after the end.
        assertThat(insurance.canHaveBillFor(YearMonth.of(2027, 6))).isFalse();
        // Before the first date, any month.
        assertThat(insurance.canHaveBillFor(YearMonth.of(2026, 10))).isTrue();
    }

    private static RecurringExpense schedule(Frequency frequency, String first, String end) {
        var details = new RecurringExpenseDetails(UUID.randomUUID(), null, "Rent", "100", frequency,
                LocalDate.parse(first), end == null ? null : LocalDate.parse(end));
        return new RecurringExpense(UUID.randomUUID(), UUID.randomUUID(), details, null, Instant.EPOCH);
    }

    private static String next(RecurringExpense schedule, String today) {
        var due = schedule.nextDueOn(LocalDate.parse(today), Set.of());
        return due == null ? null : due.toString();
    }

    /** Records a bill for each date found, so the next search finds the one after it. */
    private static List<String> dates(RecurringExpense schedule, String today, int count) {
        var recorded = new HashSet<YearMonth>();
        var found = new ArrayList<String>();
        for (int i = 0; i < count; i++) {
            var due = schedule.nextDueOn(LocalDate.parse(today), recorded);
            recorded.add(YearMonth.from(due));
            found.add(due.toString());
        }
        return found;
    }
}
