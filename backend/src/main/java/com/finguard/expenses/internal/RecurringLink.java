package com.finguard.expenses.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Says that an expense is the bill of a recurring expense for one month. Without a month, the one it is due in. */
record RecurringLink(
        @NotNull(message = "Choose a recurring expense.")
        UUID recurringExpenseId,

        @Nullable
        LocalDate period) {

    /** Any day of a month means that month. */
    RecurringLink {
        period = period == null ? null : period.withDayOfMonth(1);
    }

    /** Null removes the link. */
    record LinkRequest(@Nullable @Valid RecurringLink recurring) {
    }
}
