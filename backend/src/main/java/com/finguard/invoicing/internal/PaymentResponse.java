package com.finguard.invoicing.internal;

import com.finguard.shared.PaymentMethod;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record PaymentResponse(UUID id, UUID customerId, String customerName, LocalDate paidOn, String amount,
        PaymentMethod method, @Nullable String reference, List<PaidInvoice> invoices, @Nullable Reversal reversal) {

    record PaidInvoice(UUID invoiceId, String invoiceNumber, String amount) {
    }

    record Reversal(Instant reversedAt, String reason) {
    }

    record PaymentPage(List<PaymentResponse> payments, boolean hasMore) {
    }
}
