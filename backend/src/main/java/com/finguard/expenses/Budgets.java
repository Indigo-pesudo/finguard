package com.finguard.expenses;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Budgets for other modules. */
public interface Budgets {

    /** Every category in every month from {@code from} to {@code to}, with archived categories last. */
    List<BudgetUse> use(UUID organizationId, YearMonth from, YearMonth to);
}
