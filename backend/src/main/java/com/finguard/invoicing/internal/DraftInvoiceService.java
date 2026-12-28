package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.InvoiceResponse.InvoicePage;
import com.finguard.shared.BusinessDates;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shows invoices, and creates, changes and deletes drafts. Each change locks the invoice and is saved with its audit event. */
@Service
class DraftInvoiceService {

    static final int PAGE_SIZE = 50;
    static final String RECORD_TYPE = "INVOICE";

    private final InvoiceRepository invoices;
    private final InvoiceContentService contents;
    private final ContactDirectory contacts;
    private final OutstandingBalanceService balances;
    private final AuditLog audit;
    private final Clock clock;

    DraftInvoiceService(InvoiceRepository invoices, InvoiceContentService contents, ContactDirectory contacts,
            OutstandingBalanceService balances, AuditLog audit, Clock clock) {
        this.invoices = invoices;
        this.contents = contents;
        this.contacts = contacts;
        this.balances = balances;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public InvoicePage list(UUID organizationId, @Nullable InvoiceFilter filter, @Nullable UUID customerId, int page) {
        var found = invoices.search(organizationId, filter == null ? "ALL" : filter.name(), customerId,
                BusinessDates.today(clock), PageRequest.of(page, PAGE_SIZE));
        var owed = balances.balances(organizationId, found.map(Invoice::getId).getContent());
        Map<UUID, String> names = contacts
                .find(organizationId, found.map(Invoice::getCustomerId).stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ContactSummary::id, ContactSummary::name));
        return new InvoicePage(
                found.map(i -> InvoiceResponse.summary(i,
                        i.getStatus() == InvoiceStatus.DRAFT ? names.get(i.getCustomerId()) : i.getCustomerName(),
                        owed.get(i.getId()))).getContent(),
                found.hasNext());
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(UUID organizationId, UUID invoiceId) {
        var invoice = invoices.findByOrganizationIdAndId(organizationId, invoiceId)
                .orElseThrow(InvoiceRepository::notFound);
        return InvoiceResponse.from(invoice, customerName(organizationId, invoice),
                balances.balance(organizationId, invoiceId));
    }

    @Transactional
    public InvoiceResponse create(UUID organizationId, UUID userId, InvoiceDetails details) {
        var content = contents.prepare(organizationId, details);
        var invoice = invoices.saveAndFlush(new Invoice(organizationId, content, clock.instant()));
        var customerName = content.customer().name();
        audit.record(organizationId, userId, "INVOICE_DRAFT_CREATED", RECORD_TYPE, invoice.getId(),
                Change.between(Map.of(), invoice.values(customerName)));
        return InvoiceResponse.from(invoice, customerName, null);
    }

    @Transactional
    public InvoiceResponse update(UUID organizationId, UUID userId, UUID invoiceId, long expectedVersion,
            InvoiceDetails details) {
        var invoice = invoices.lockDraft(organizationId, invoiceId, expectedVersion);
        var content = contents.prepare(organizationId, details);
        var before = invoice.values(customerName(organizationId, invoice));
        invoice.replaceContent(content, clock.instant());
        invoices.flush();
        var customerName = content.customer().name();
        var changes = Change.between(before, invoice.values(customerName));
        if (!changes.isEmpty()) {
            // Always names the customer, so the event makes sense by itself.
            changes.putIfAbsent("customerName", new Change(customerName, customerName));
            audit.record(organizationId, userId, "INVOICE_DRAFT_UPDATED", RECORD_TYPE, invoiceId, changes);
        }
        return InvoiceResponse.from(invoice, customerName, null);
    }

    @Transactional
    public void delete(UUID organizationId, UUID userId, UUID invoiceId, long expectedVersion) {
        var invoice = invoices.lockDraft(organizationId, invoiceId, expectedVersion);
        var changes = new LinkedHashMap<String, Change>();
        invoice.values(customerName(organizationId, invoice))
                .forEach((field, value) -> changes.put(field, new Change(value, null)));
        invoices.delete(invoice);
        invoices.flush();
        audit.record(organizationId, userId, "INVOICE_DRAFT_DELETED", RECORD_TYPE, invoiceId, changes);
    }

    /** A draft follows the contact. An issued invoice keeps the name it was issued with. */
    private String customerName(UUID organizationId, Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            return invoice.getCustomerName();
        }
        return contacts.find(organizationId, List.of(invoice.getCustomerId())).getFirst().name();
    }
}
