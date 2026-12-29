package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.PaymentResponse.Reversal;
import com.finguard.invoicing.internal.TdsRepository.CustomerTotal;
import com.finguard.invoicing.internal.TdsResponse.CustomerTds;
import com.finguard.invoicing.internal.TdsResponse.TdsYear;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tax that customers deducted. PaymentService records it together with a payment, and this records it alone. Both lock
 * the invoice first, so cash, TDS and credits together can never be more than the invoice.
 */
@Service
class TdsService {

    private static final String RECORD_TYPE = "TDS_DEDUCTION";

    private final TdsRepository deductions;
    private final InvoiceRepository invoices;
    private final OutstandingBalanceService balances;
    private final ContactDirectory contacts;
    private final AuditLog audit;
    private final Clock clock;

    TdsService(TdsRepository deductions, InvoiceRepository invoices, OutstandingBalanceService balances,
            ContactDirectory contacts, AuditLog audit, Clock clock) {
        this.deductions = deductions;
        this.invoices = invoices;
        this.balances = balances;
        this.contacts = contacts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TdsResponse> ofInvoice(UUID organizationId, UUID invoiceId) {
        invoices.findByOrganizationIdAndId(organizationId, invoiceId).orElseThrow(InvoiceRepository::notFound);
        return responses(organizationId,
                deductions.findByOrganizationIdAndInvoiceIdOrderByDeductedOnDescIdDesc(organizationId, invoiceId));
    }

    /** {@code financialYear} is the year in which it starts. */
    @Transactional(readOnly = true)
    public TdsYear year(UUID organizationId, int financialYear, int page) {
        var from = LocalDate.of(financialYear, 4, 1);
        var to = from.plusYears(1).minusDays(1);
        var totals = deductions.totals(organizationId, from, to);
        var names = names(organizationId, totals.stream().map(CustomerTotal::customerId).toList());
        var found = deductions.findByOrganizationIdAndDeductedOnBetweenOrderByDeductedOnDescIdDesc(organizationId, from,
                to, PageRequest.of(page, PaymentService.PAGE_SIZE));
        return new TdsYear(from, to,
                totals.stream().map(CustomerTotal::total).reduce(Money.ZERO, BigDecimal::add).toString(),
                totals.stream().map(t -> new CustomerTds(t.customerId(), names.get(t.customerId()),
                                t.total().toString()))
                        .sorted(Comparator.comparing(CustomerTds::customerName).thenComparing(CustomerTds::customerId))
                        .toList(),
                responses(organizationId, found.getContent()), found.hasNext());
    }

    /** Sending the same deduction again with the same key returns the first one. */
    @Transactional
    public TdsResponse record(UUID organizationId, UUID userId, UUID invoiceId, UUID idempotencyKey,
            TdsDetails details) {
        var invoice = invoices.findAndLock(organizationId, invoiceId).orElseThrow(InvoiceRepository::notFound);
        details.check(BusinessDates.today(clock));
        var hash = details.hash(invoiceId);
        // Looked up only now: a request sent twice at once has waited here for the first one to finish.
        var earlier = deductions.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!earlier.get().getRequestHash().equals(hash)) {
                throw keyAlreadyUsed();
            }
            return response(organizationId, earlier.get());
        }
        var balance = balances.balance(organizationId, invoiceId);
        if (balance == null) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_ISSUED",
                    "TDS can only be recorded on an issued invoice. Reload the page to see its status.");
        }
        if (PaymentDetails.money(details.amount()).compareTo(new BigDecimal(balance.outstanding())) > 0) {
            throw ApiException.invalidField("amount", "Only ₹" + balance.outstanding() + " is still owed on "
                    + invoice.getInvoiceNumber() + ".");
        }
        var deduction = save(TdsDeduction.alone(organizationId, userId, invoice, details, idempotencyKey, hash,
                clock.instant()));
        var response = response(organizationId, deduction);
        audit.record(organizationId, userId, "TDS_RECORDED", RECORD_TYPE, deduction.getId(),
                Change.between(Map.of(), values(response)));
        return response;
    }

    /** The invoice is owed again. */
    @Transactional
    public TdsResponse reverse(UUID organizationId, UUID userId, UUID deductionId, String reason) {
        var deduction = find(organizationId, deductionId);
        if (deduction.getPaymentId() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "TDS_BELONGS_TO_PAYMENT",
                    "This TDS was recorded with a payment. Reverse the payment, then record it again correctly.");
        }
        invoices.findAndLock(organizationId, deduction.getInvoiceId()).orElseThrow(InvoiceRepository::notFound);
        if (deductions.reverseOnce(organizationId, deductionId, userId, reason, clock.instant()) == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "TDS_ALREADY_REVERSED",
                    "This TDS has already been reversed. Reload the page to see it.");
        }
        var response = response(organizationId, find(organizationId, deductionId));
        var values = values(response);
        values.put("reversalReason", reason);
        audit.record(organizationId, userId, "TDS_REVERSED", RECORD_TYPE, deductionId,
                Change.between(Map.of(), values));
        return response;
    }

    private TdsDeduction find(UUID organizationId, UUID deductionId) {
        return deductions.findByOrganizationIdAndId(organizationId, deductionId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This TDS entry does not exist."));
    }

    /** One key for two different invoices can meet here. */
    private TdsDeduction save(TdsDeduction deduction) {
        try {
            return deductions.saveAndFlush(deduction);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_tds_deductions_idempotency_key")) {
                throw keyAlreadyUsed();
            }
            throw e;
        }
    }

    private static ApiException keyAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_USED",
                "This form has already recorded TDS with other details. Check the invoice before trying again.");
    }

    private Map<UUID, String> names(UUID organizationId, Collection<UUID> customerIds) {
        return contacts.find(organizationId, customerIds.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ContactSummary::id, ContactSummary::name));
    }

    private TdsResponse response(UUID organizationId, TdsDeduction deduction) {
        return responses(organizationId, List.of(deduction)).getFirst();
    }

    private List<TdsResponse> responses(UUID organizationId, List<TdsDeduction> found) {
        var names = names(organizationId, found.stream().map(TdsDeduction::getCustomerId).toList());
        var numbers = invoices.findByOrganizationIdAndIdIn(organizationId,
                        found.stream().map(TdsDeduction::getInvoiceId).distinct().toList()).stream()
                .collect(Collectors.toMap(Invoice::getId, Invoice::getInvoiceNumber));
        return found.stream().map(t -> new TdsResponse(t.getId(), t.getDeductedOn(), t.getAmount().toString(),
                t.getInvoiceId(), numbers.get(t.getInvoiceId()), t.getCustomerId(), names.get(t.getCustomerId()),
                t.getPaymentId(), t.getReversedAt() == null ? null
                        : new Reversal(t.getReversedAt(), t.getReversalReason()))).toList();
    }

    private static Map<String, Object> values(TdsResponse tds) {
        var values = new LinkedHashMap<String, Object>();
        values.put("customerName", tds.customerName());
        values.put("invoiceNumber", tds.invoiceNumber());
        values.put("tdsAmount", tds.amount());
        values.put("deductedOn", tds.deductedOn().toString());
        return values;
    }
}
