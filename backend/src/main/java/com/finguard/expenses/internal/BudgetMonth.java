package com.finguard.expenses.internal;

import com.finguard.expenses.BudgetUse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code month} is its first day. The limits of a month that is over cannot change. */
record BudgetMonth(LocalDate month, boolean over, List<CategoryBudget> categories) {

    /** {@code left} is negative when more than the limit was spent. */
    record CategoryBudget(UUID categoryId, String categoryName, boolean archived, @Nullable String limit,
            String spent, @Nullable String left, @Nullable String percentage, BudgetUse.Level level) {

        static CategoryBudget from(BudgetUse use) {
            var limit = use.limit();
            return new CategoryBudget(use.categoryId(), use.categoryName(), use.archived(),
                    limit == null ? null : limit.toString(), use.spent().toString(),
                    limit == null ? null : limit.subtract(use.spent()).toString(), use.percentage(), use.level());
        }
    }
}
