package com.finguard.expenses.internal;

import com.finguard.expenses.internal.ExpenseDetails.ExpensePaymentDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** The version makes sure that the user has seen the amount being paid. */
record MarkPaidRequest(@NotNull Long version, @NotNull @Valid ExpensePaymentDetails payment) {
}
