package com.finguard.invoicing.internal;

import com.finguard.organization.GstStatus;
import java.util.Collection;
import org.jspecify.annotations.Nullable;

/** The title of an issued invoice. See docs/adr/0007-issuing-invoices.md for the GST rules behind it. */
enum DocumentType {
    TAX_INVOICE, BILL_OF_SUPPLY, INVOICE_CUM_BILL_OF_SUPPLY, INVOICE;

    /** {@code treatments} has one entry per line. They are null when the business cannot charge GST. */
    static DocumentType of(GstStatus seller, Collection<@Nullable TaxTreatment> treatments) {
        return switch (seller) {
            case UNREGISTERED -> INVOICE;
            case COMPOSITION -> BILL_OF_SUPPLY;
            case REGULAR -> {
                if (treatments.stream().allMatch(t -> t == TaxTreatment.TAXABLE)) {
                    yield TAX_INVOICE;
                }
                yield treatments.contains(TaxTreatment.TAXABLE) ? INVOICE_CUM_BILL_OF_SUPPLY : BILL_OF_SUPPLY;
            }
        };
    }
}
