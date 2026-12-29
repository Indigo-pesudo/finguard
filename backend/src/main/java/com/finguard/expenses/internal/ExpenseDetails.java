package com.finguard.expenses.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import com.finguard.shared.PaymentMethod;
import com.finguard.shared.RequestHash;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * An expense as entered. {@code payment} is only for a new expense that has already been paid. {@code recurring} is
 * also only for a new one, because the link of a saved expense has its own request.
 */
record ExpenseDetails(
        @NotNull(message = "Choose a category.")
        UUID categoryId,

        @Nullable
        UUID vendorId,

        @NotNull(message = "Enter what it was for.")
        @Size(max = 200, message = "Use a description of up to 200 characters.")
        String description,

        @NotNull(message = "Enter the amount.")
        @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.")
        String amount,

        @NotNull(message = "Enter the expense date.")
        LocalDate expenseDate,

        @Nullable
        LocalDate dueDate,

        @Nullable
        @Valid
        ExpensePaymentDetails payment,

        @Nullable
        @Valid
        RecurringLink recurring) {

    record ExpensePaymentDetails(
            @NotNull(message = "Enter the payment date.")
            LocalDate paidOn,

            @NotNull(message = "Choose how it was paid.")
            PaymentMethod method,

            @Nullable
            @Size(max = 100, message = "Use a reference of up to 100 characters.")
            String reference) {

        ExpensePaymentDetails {
            reference = blankToNull(reference);
        }

        void check(LocalDate today) {
            checkNotLater("payment.paidOn", paidOn, today, "The payment date cannot be in the future.");
        }
    }

    ExpenseDetails {
        description = blankToNull(description);
        amount = blankToNull(amount);
        // Most small costs are due at once.
        dueDate = dueDate == null ? expenseDate : dueDate;
    }

    /** Rules that do not need the database. */
    void check(LocalDate today) {
        checkNotLater("expenseDate", expenseDate, today, "The expense date cannot be in the future.");
        BusinessDates.check("dueDate", dueDate);
        if (dueDate.isBefore(expenseDate)) {
            throw ApiException.invalidField("dueDate", "The due date cannot be before the expense date.");
        }
        if (money().signum() == 0) {
            throw ApiException.invalidField("amount", "The amount must be above 0.");
        }
        if (payment != null) {
            payment.check(today);
        }
    }

    BigDecimal money() {
        return Money.round(new BigDecimal(amount));
    }

    String hash() {
        // The length shows where the description ends, because it can contain the separator.
        var content = Stream.of(categoryId, vendorId, money(), expenseDate, dueDate, description.length(),
                description, payment == null ? null : payment.paidOn(), payment == null ? null : payment.method(),
                payment == null ? null : payment.reference()).map(String::valueOf).collect(Collectors.joining("|"));
        // Only added when present, so the hashes saved before recurring expenses existed stay correct.
        return RequestHash.of(recurring == null ? content
                : content + "|" + recurring.recurringExpenseId() + "|" + recurring.period());
    }

    private static void checkNotLater(String field, LocalDate date, LocalDate today, String message) {
        BusinessDates.check(field, date);
        if (date.isAfter(today)) {
            throw ApiException.invalidField(field, message);
        }
    }

    static @Nullable String blankToNull(@Nullable String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
