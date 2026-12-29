package com.finguard.expenses.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A recurring expense as entered. */
record RecurringExpenseDetails(
        @NotNull(message = "Choose a category.")
        UUID categoryId,

        @Nullable
        UUID vendorId,

        @NotNull(message = "Enter what it is for.")
        @Size(max = 200, message = "Use a description of up to 200 characters.")
        String description,

        @NotNull(message = "Enter the amount.")
        @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.")
        String amount,

        @NotNull(message = "Choose how often it is due.")
        Frequency frequency,

        @NotNull(message = "Enter the next due date.")
        LocalDate firstDueOn,

        @Nullable
        LocalDate endsOn) {

    RecurringExpenseDetails {
        description = ExpenseDetails.blankToNull(description);
        amount = ExpenseDetails.blankToNull(amount);
    }

    /** Rules that do not need the database. */
    void check() {
        BusinessDates.check("firstDueOn", firstDueOn);
        if (endsOn != null) {
            BusinessDates.check("endsOn", endsOn);
        }
        if (money().signum() == 0) {
            throw ApiException.invalidField("amount", "The amount must be above 0.");
        }
    }

    BigDecimal money() {
        return Money.round(new BigDecimal(amount));
    }
}
