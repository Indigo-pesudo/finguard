package com.finguard.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Recorded expenses for other modules, paid or not. Void expenses never count. */
public interface ExpenseHistory {

    /** Dated on or after {@code from}, oldest first. Those of the same day are in the order they were recorded. */
    List<PastExpense> since(UUID organizationId, LocalDate from);

    record PastExpense(UUID id, UUID categoryId, String categoryName, @Nullable UUID vendorId,
            @Nullable String vendorName, String description, BigDecimal amount, LocalDate date) {
    }
}
