package com.finguard.expenses.internal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code nextDueOn} is the next date without a bill, or null when nothing more is due. */
record RecurringExpenseResponse(UUID id, UUID categoryId, String categoryName, @Nullable UUID vendorId,
        @Nullable String vendorName, String description, String amount, Frequency frequency, LocalDate firstDueOn,
        @Nullable LocalDate endsOn, @Nullable LocalDate nextDueOn, long version) {

    /** Expenses of the last 12 months. The {@code suggested} ones look alike and belong to nothing yet. */
    record RecurringBills(List<ExpenseResponse> linked, List<ExpenseResponse> suggested) {
    }
}
