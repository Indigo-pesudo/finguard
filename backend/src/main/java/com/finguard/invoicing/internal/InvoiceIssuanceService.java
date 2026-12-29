package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.Invoice.Content;
import com.finguard.invoicing.internal.InvoiceNumberingService.Series;
import com.finguard.organization.BusinessProfiles;
import com.finguard.organization.BusinessProfiles.BusinessProfile;
import com.finguard.organization.GstStatus;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Issues and voids invoices. Each is one transaction: if any step fails, nothing is saved. */
@Service
class InvoiceIssuanceService {

    /** From this value, GST rule 46(e) asks for the address of a customer without a GSTIN. */
    private static final BigDecimal ADDRESS_NEEDED_FROM = new BigDecimal("50000");

    private final InvoiceRepository invoices;
    private final InvoiceContentService contents;
    private final InvoiceNumberingService numbering;
    private final BusinessProfiles businesses;
    private final OutstandingBalanceService balances;
    private final AuditLog audit;
    private final Clock clock;

    InvoiceIssuanceService(InvoiceRepository invoices, InvoiceContentService contents,
            InvoiceNumberingService numbering, BusinessProfiles businesses,
            OutstandingBalanceService balances, AuditLog audit, Clock clock) {
        this.invoices = invoices;
        this.contents = contents;
        this.numbering = numbering;
        this.businesses = businesses;
        this.balances = balances;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public InvoiceResponse issue(UUID organizationId, UUID userId, UUID invoiceId, IssueRequest reviewed) {
        var invoice = invoices.lockDraft(organizationId, invoiceId, reviewed.version());
        var now = clock.instant();
        if (invoice.getInvoiceDate().isAfter(BusinessDates.today(clock))) {
            throw ApiException.invalidField("invoiceDate", "The invoice date cannot be in the future.");
        }
        // Settings, contacts and rates may have changed since the draft was saved.
        var content = contents.prepare(organizationId, invoice.details());
        if (!invoice.hasSameAmounts(content) || !invoice.getTotal().toString().equals(reviewed.total())) {
            throw new ApiException(HttpStatus.CONFLICT, "AMOUNTS_CHANGED",
                    "The amounts have changed since this draft was saved. Save it again, check it, then issue it.");
        }
        var seller = businesses.get(organizationId);
        var type = DocumentType.of(seller.gstStatus(),
                invoice.getLines().stream().map(InvoiceLine::getTaxTreatment).toList());
        checkCustomer(seller, content, type);

        var number = numbering.next(Series.INVOICE, organizationId, seller.invoicePrefix(), invoice.getInvoiceDate());
        invoice.issue(number, type, seller, content.customer(), now);
        invoices.flush();
        audit.record(organizationId, userId, "INVOICE_ISSUED", DraftInvoiceService.RECORD_TYPE, invoiceId,
                Change.between(Map.of(), summary(invoice)));
        return InvoiceResponse.from(invoice, invoice.getCustomerName(),
                balances.balance(organizationId, invoiceId));
    }

    /** The number and all details remain. Voiding cannot be undone. */
    @Transactional
    public InvoiceResponse voidInvoice(UUID organizationId, UUID userId, UUID invoiceId, VoidRequest request) {
        var invoice = invoices.lockIssued(organizationId, invoiceId, request.version());
        // The lock on the invoice also keeps new payments, TDS and credit notes waiting.
        var balance = balances.balance(organizationId, invoiceId);
        if (balance != null && new BigDecimal(balance.received()).signum() > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_HAS_PAYMENTS",
                    "This invoice has payments. Reverse them before voiding it.");
        }
        if (balance != null && new BigDecimal(balance.deducted()).signum() > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_HAS_TDS",
                    "This invoice has TDS. Reverse it before voiding the invoice.");
        }
        if (balance != null && new BigDecimal(balance.credited()).signum() > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_HAS_CREDIT_NOTES",
                    "This invoice has credit notes. Void them before voiding it.");
        }
        invoice.voidIt(request.reason(), clock.instant());
        invoices.flush();
        var values = summary(invoice);
        values.put("voidReason", request.reason());
        audit.record(organizationId, userId, "INVOICE_VOIDED", DraftInvoiceService.RECORD_TYPE, invoiceId,
                Change.between(Map.of(), values));
        return InvoiceResponse.from(invoice, invoice.getCustomerName(), null);
    }

    /** GST rules 46, 46A and 49. They do not apply to a business without GST registration. */
    private static void checkCustomer(BusinessProfile seller, Content content, DocumentType type) {
        ContactSummary customer = content.customer();
        var registered = customer.gstin() != null;
        if (type == DocumentType.INVOICE_CUM_BILL_OF_SUPPLY && registered) {
            throw ApiException.invalidField("lines", "This customer has a GSTIN. Put taxable items on one invoice, "
                    + "and exempt or nil-rated items on another.");
        }
        if (seller.gstStatus() == GstStatus.UNREGISTERED || customer.address() != null) {
            return;
        }
        if (registered) {
            throw ApiException.invalidField("customerId",
                    "This customer has a GSTIN, so the invoice needs an address. Add it to the contact.");
        }
        var taxable = content.lines().stream()
                .filter(line -> line.rate() != null && line.rate().getTreatment() == TaxTreatment.TAXABLE)
                .map(line -> line.calculated().amounts().taxable()).reduce(Money.ZERO, BigDecimal::add);
        if (taxable.compareTo(ADDRESS_NEEDED_FROM) >= 0) {
            throw ApiException.invalidField("customerId",
                    "From ₹50,000, the invoice needs the customer's address. Add it to the contact.");
        }
    }

    private static Map<String, Object> summary(Invoice invoice) {
        var values = new LinkedHashMap<String, Object>();
        values.put("invoiceNumber", invoice.getInvoiceNumber());
        values.put("customerName", invoice.getCustomerName());
        values.put("total", invoice.getTotal().toString());
        return values;
    }
}
