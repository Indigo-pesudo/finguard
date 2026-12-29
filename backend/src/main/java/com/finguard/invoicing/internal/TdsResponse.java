package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.PaymentResponse.Reversal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code paymentId} is set when it was entered with a payment. It is then reversed with that payment. */
record TdsResponse(UUID id, LocalDate deductedOn, String amount, UUID invoiceId, String invoiceNumber,
        UUID customerId, String customerName, @Nullable UUID paymentId, @Nullable Reversal reversal) {

    /** One financial year. The totals leave out what was reversed. The list includes it, newest first. */
    record TdsYear(LocalDate from, LocalDate to, String total, List<CustomerTds> customers,
            List<TdsResponse> deductions, boolean hasMore) {
    }

    record CustomerTds(UUID customerId, String customerName, String total) {
    }
}
