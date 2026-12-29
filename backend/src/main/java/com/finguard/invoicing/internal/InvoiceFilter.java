package com.finguard.invoicing.internal;

/** The choices for the invoice list. OUTSTANDING means that anything is still owed. */
enum InvoiceFilter {
    DRAFT, ISSUED, OUTSTANDING, UNPAID, PARTLY_PAID, PAID, CREDITED, OVERDUE, VOID
}
