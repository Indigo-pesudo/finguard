package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.RequestHash;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.UUID;

/** Tax deducted by the customer, entered without a payment. */
record TdsDetails(
        @NotNull(message = "Enter the date of the deduction.")
        LocalDate deductedOn,

        @NotNull(message = "Enter the amount.")
        @Pattern(regexp = PaymentDetails.AMOUNT, message = PaymentDetails.AMOUNT_MESSAGE)
        String amount) {

    TdsDetails {
        amount = PaymentDetails.blankToNull(amount);
    }

    /** Rules that do not need the database. */
    void check(LocalDate today) {
        BusinessDates.check("deductedOn", deductedOn);
        if (deductedOn.isAfter(today)) {
            throw ApiException.invalidField("deductedOn", "The date cannot be in the future.");
        }
        if (PaymentDetails.money(amount).signum() == 0) {
            throw ApiException.invalidField("amount", "The amount must be above 0.");
        }
    }

    String hash(UUID invoiceId) {
        return RequestHash.of(invoiceId + "|" + deductedOn + "|" + PaymentDetails.money(amount));
    }
}
