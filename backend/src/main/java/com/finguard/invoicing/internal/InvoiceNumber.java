package com.finguard.invoicing.internal;

import java.time.LocalDate;

/** Such as INV/26-27/0001. {@code financialYear} is the year in which it starts. */
record InvoiceNumber(int financialYear, int sequence, String text) {

    static final int LAST_SEQUENCE = 99_999;

    static InvoiceNumber of(String prefix, int financialYear, int sequence) {
        return new InvoiceNumber(financialYear, sequence, "%s/%02d-%02d/%04d".formatted(prefix, financialYear % 100,
                (financialYear + 1) % 100, sequence));
    }

    /** Financial years start on 1 April. */
    static int financialYear(LocalDate date) {
        return date.minusMonths(3).getYear();
    }
}
