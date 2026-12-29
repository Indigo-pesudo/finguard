package com.finguard.invoicing.internal;

enum PaymentStatus {
    UNPAID, PARTLY_PAID, PAID,
    /** Settled only by credit notes, without any payment. */
    CREDITED
}
