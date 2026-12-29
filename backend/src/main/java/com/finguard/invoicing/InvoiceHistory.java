package com.finguard.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** How invoices are being paid, for other modules. Drafts, void invoices and reversed payments never count. */
public interface InvoiceHistory {

    /** Something is still owed, and the due date is before {@code today}. */
    List<OverdueInvoice> overdue(UUID organizationId, LocalDate today);

    /** Something is still owed, whether it is due yet or not. By due date. */
    List<OpenInvoice> open(UUID organizationId);

    /** The total of customer payments dated after {@code date} that are not reversed. */
    BigDecimal receivedAfter(UUID organizationId, LocalDate date);

    /**
     * The invoices of each customer that were paid in full last, at most {@code perCustomer} of them. Newest first.
     * Invoices for ₹0 are left out, because nobody paid them.
     */
    List<PaidInvoice> lastPaid(UUID organizationId, int perCustomer);

    record OpenInvoice(UUID id, String number, UUID customerId, String customerName, LocalDate dueDate,
            BigDecimal outstanding) {
    }

    record OverdueInvoice(UUID id, String number, String customerName, LocalDate dueDate, BigDecimal outstanding) {
    }

    /** {@code paidOn} is the date of the latest payment. */
    record PaidInvoice(UUID id, UUID customerId, String customerName, LocalDate dueDate, LocalDate paidOn) {
    }
}
