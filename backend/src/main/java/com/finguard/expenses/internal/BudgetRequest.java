package com.finguard.expenses.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.jspecify.annotations.Nullable;

/** The limit from {@code month} on. Any day of a month means that month. Without an amount, there is no limit. */
record BudgetRequest(
        @NotNull(message = "Choose a month.")
        LocalDate month,

        @Nullable
        @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.")
        String amount) {

    BudgetRequest {
        amount = ExpenseDetails.blankToNull(amount);
    }

    void check(YearMonth current) {
        BusinessDates.check("month", month);
        if (YearMonth.from(month).isBefore(current)) {
            throw ApiException.invalidField("month", "This month is over, so its limit can no longer change.");
        }
        if (amount != null && new BigDecimal(amount).signum() == 0) {
            throw ApiException.invalidField("amount", "The limit must be above 0. Leave it empty for no limit.");
        }
    }

    @Nullable BigDecimal money() {
        return amount == null ? null : Money.round(new BigDecimal(amount));
    }
}
