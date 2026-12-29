package com.finguard.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Recorded expenses for other modules, paid or not. Void expenses never count. */
public interface ExpenseHistory {

    /** Dated on or after {@code from}, oldest first. Those of the same day are in the order they were recorded. */
    List<PastExpense> since(UUID organizationId, LocalDate from);

    /** Bills that are not paid yet, by due date. */
    List<UnpaidExpense> unpaid(UUID organizationId);

    /**
     * Payments that are not reversed, by category and by the month they were paid in, from the month of {@code from}.
     * Without bills of recurring expenses.
     */
    List<MonthOfPayments> paidByMonth(UUID organizationId, LocalDate from);

    /** The first payment that is not reversed, also for recurring expenses. Null when nothing was ever paid. */
    @Nullable LocalDate firstPaidOn(UUID organizationId);

    /** The total of payments dated after {@code date} that are not reversed. */
    BigDecimal paidAfter(UUID organizationId, LocalDate date);

    record UnpaidExpense(UUID id, UUID categoryId, BigDecimal amount, LocalDate dueDate, boolean recurring) {
    }

    record MonthOfPayments(UUID categoryId, String categoryName, YearMonth month, BigDecimal amount) {
    }

    record PastExpense(UUID id, UUID categoryId, String categoryName, @Nullable UUID vendorId,
            @Nullable String vendorName, String description, BigDecimal amount, LocalDate date) {
    }
}
