package com.finguard.invoicing.internal;

/** UTGST appears on invoices only. Tax rates store SGST, and the seller's state decides which one applies. */
enum TaxType {
    CGST, SGST, UTGST, IGST
}
