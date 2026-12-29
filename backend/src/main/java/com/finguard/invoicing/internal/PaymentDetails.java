package com.finguard.invoicing.internal;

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
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** A payment as entered. Its allocations say how much of it pays each invoice. */
record PaymentDetails(
        @NotNull(message = "Choose a customer.")
        UUID customerId,

        @NotNull(message = "Enter the payment date.")
        LocalDate paidOn,

        @NotNull(message = "Enter the amount.")
        @Pattern(regexp = AMOUNT, message = AMOUNT_MESSAGE)
        String amount,

        @NotNull(message = "Choose how it was paid.")
        PaymentMethod method,

        @Nullable
        @Size(max = 100, message = "Use a reference of up to 100 characters.")
        String reference,

        @NotNull(message = "Enter an amount for at least one invoice.")
        @Size(min = 1, max = 100, message = "Enter an amount for between 1 and 100 invoices.")
        List<@NotNull(message = "Fill in this invoice.") @Valid Allocation> allocations) {

    static final String AMOUNT = "\\d{1,12}(\\.\\d{1,2})?";
    static final String AMOUNT_MESSAGE = "Enter an amount with up to 2 decimals.";

    record Allocation(
            @NotNull(message = "Choose an invoice.")
            UUID invoiceId,

            @NotNull(message = "Enter an amount.")
            @Pattern(regexp = AMOUNT, message = AMOUNT_MESSAGE)
            String amount,

            /** Tax that the customer deducted besides the amount. It is not part of the money received. */
            @Nullable
            @Pattern(regexp = AMOUNT, message = AMOUNT_MESSAGE)
            String tds) {

        Allocation {
            amount = blankToNull(amount);
            tds = blankToNull(tds);
        }

        BigDecimal deducted() {
            return tds == null ? Money.ZERO : money(tds);
        }
    }

    PaymentDetails {
        amount = blankToNull(amount);
        reference = blankToNull(reference);
    }

    /** Rules that do not need the database. */
    void check(LocalDate today) {
        BusinessDates.check("paidOn", paidOn);
        if (paidOn.isAfter(today)) {
            throw ApiException.invalidField("paidOn", "The payment date cannot be in the future.");
        }
        if (money(amount).signum() == 0) {
            throw ApiException.invalidField("amount", "The amount must be above 0.");
        }
        var invoiceIds = new HashSet<UUID>();
        for (int i = 0; i < allocations.size(); i++) {
            if (money(allocations.get(i).amount()).signum() == 0) {
                throw ApiException.invalidField(path(i, "amount"), "The amount must be above 0.");
            }
            if (!invoiceIds.add(allocations.get(i).invoiceId())) {
                throw ApiException.invalidField(path(i, "invoiceId"), "This invoice is listed twice.");
            }
        }
        var sum = allocations.stream().map(a -> money(a.amount())).reduce(Money.ZERO, BigDecimal::add);
        if (sum.compareTo(money(amount)) != 0) {
            throw ApiException.invalidField("amount", "The invoices add up to ₹" + sum
                    + ". That must be the same as the amount received.");
        }
    }

    /** The same for the same payment, however its numbers or invoices are written. */
    String hash() {
        var split = allocations.stream().map(a -> a.invoiceId() + "=" + money(a.amount())
                        // Only when there is some, so forms sent before TDS existed still match.
                        + (a.deducted().signum() == 0 ? "" : "+" + a.deducted())).sorted()
                .collect(Collectors.joining(","));
        // The reference is last, because it is the only free text.
        var content = String.join("|", customerId.toString(), paidOn.toString(), money(amount).toString(),
                method.name(), split, reference == null ? "" : reference);
        return RequestHash.of(content);
    }

    static BigDecimal money(String text) {
        return Money.round(new BigDecimal(text));
    }

    /** Errors in allocations use names such as "allocations[0].amount". */
    static String path(int index, String field) {
        return "allocations[" + index + "]." + field;
    }

    static @Nullable String blankToNull(@Nullable String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
