package com.finguard.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What recurring expenses will cost, for other modules. */
public interface ExpensePlans {

    /**
     * Every due date up to {@code until} whose month has no bill yet, also those that have passed. With a bill, paid or
     * not, the bill counts instead. Oldest first.
     */
    List<PlannedExpense> withoutBill(UUID organizationId, LocalDate until);

    record PlannedExpense(UUID recurringExpenseId, String description, BigDecimal amount, LocalDate dueOn) {
    }
}
