package com.finguard.invoicing.internal;

import com.finguard.shared.PaymentMethod;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record PaymentResponse(UUID id, UUID customerId, String customerName, LocalDate paidOn, String amount,
        PaymentMethod method, @Nullable String reference, List<PaidInvoice> invoices, @Nullable Reversal reversal) {

    /** {@code tds} is tax that the customer deducted, and is not part of the amount. */
    record PaidInvoice(UUID invoiceId, String invoiceNumber, String amount, @Nullable String tds) {
    }

    record Reversal(Instant reversedAt, String reason) {
    }

    record PaymentPage(List<PaymentResponse> payments, boolean hasMore) {
    }
}
