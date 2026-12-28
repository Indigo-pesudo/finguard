package com.finguard.expenses.internal;

/** Overdue expenses are the unpaid ones whose due date has passed. */
enum ExpenseFilter {
    UNPAID, OVERDUE, PAID, VOID
}
