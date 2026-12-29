package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.invoicing.internal.CreditCalculationService.Credit;
import com.finguard.invoicing.internal.CreditNoteResponse.CreditPreview;
import com.finguard.invoicing.internal.CreditNoteResponse.CreditableInvoice;
import com.finguard.invoicing.internal.InvoiceNumberingService.Series;
import com.finguard.organization.BusinessProfiles;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues and voids credit notes. Both lock the invoice first, as payments do, so credits and payments together can
 * never be more than the invoice.
 */
@Service
class CreditNoteService {

    private static final String RECORD_TYPE = "CREDIT_NOTE";

    private final CreditNoteRepository creditNotes;
    private final InvoiceRepository invoices;
    private final CreditCalculationService calculation;
    private final OutstandingBalanceService balances;
    private final InvoiceNumberingService numbering;
    private final BusinessProfiles businesses;
    private final AuditLog audit;
    private final Clock clock;

    CreditNoteService(CreditNoteRepository creditNotes, InvoiceRepository invoices,
            CreditCalculationService calculation, OutstandingBalanceService balances,
            InvoiceNumberingService numbering, BusinessProfiles businesses, AuditLog audit, Clock clock) {
        this.creditNotes = creditNotes;
        this.invoices = invoices;
        this.calculation = calculation;
        this.balances = balances;
        this.numbering = numbering;
        this.businesses = businesses;
        this.audit = audit;
        this.clock = clock;
    }

    /** Newest first, with the void ones. */
    @Transactional(readOnly = true)
    public List<CreditNoteResponse> list(UUID organizationId, UUID invoiceId) {
        find(organizationId, invoiceId);
        return creditNotes.findByOrganizationIdAndInvoiceIdOrderByIdDesc(organizationId, invoiceId).stream()
                .map(CreditNoteResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public CreditNoteResponse get(UUID organizationId, UUID creditNoteId) {
        return CreditNoteResponse.from(creditNote(organizationId, creditNoteId));
    }

    /** What is left to credit on each line, whether or not that much is still owed. */
    @Transactional(readOnly = true)
    public CreditableInvoice creditable(UUID organizationId, UUID invoiceId) {
        var invoice = issued(find(organizationId, invoiceId));
        var left = remaining(organizationId, invoice);
        return new CreditableInvoice(outstanding(organizationId, invoiceId).toString(),
                left.lines().isEmpty() ? null : CreditNoteResponse.amounts(left));
    }

    @Transactional(readOnly = true)
    public CreditPreview preview(UUID organizationId, UUID invoiceId, CreditNoteDetails details) {
        var invoice = issued(find(organizationId, invoiceId));
        var amounts = details.check(invoice.getInvoiceDate(), BusinessDates.today(clock));
        var credit = calculate(organizationId, invoice, details, amounts);
        return new CreditPreview(CreditNoteResponse.amounts(credit),
                outstanding(organizationId, invoiceId).subtract(credit.total()).toString());
    }

    /** Sending the same credit note again with the same key returns the first one. */
    @Transactional
    public CreditNoteResponse issue(UUID organizationId, UUID userId, UUID invoiceId, UUID idempotencyKey,
            CreditNoteDetails details) {
        var invoice = lock(organizationId, invoiceId);
        var amounts = details.check(invoice.getInvoiceDate(), BusinessDates.today(clock));
        var hash = details.hash(invoiceId, amounts);
        // Looked up only now: a request sent twice at once has waited here for the first one to finish.
        var earlier = creditNotes.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!earlier.get().getRequestHash().equals(hash)) {
                throw keyAlreadyUsed();
            }
            return CreditNoteResponse.from(earlier.get());
        }
        var credit = calculate(organizationId, issued(invoice), details, amounts);
        if (!credit.total().toString().equals(details.total())) {
            throw new ApiException(HttpStatus.CONFLICT, "AMOUNTS_CHANGED",
                    "The amounts have changed since you checked them. Check them again, then issue the credit note.");
        }
        var number = numbering.next(Series.CREDIT_NOTE, organizationId,
                numbering.creditNotePrefix(organizationId, businesses.get(organizationId).invoicePrefix(),
                        details.creditDate()), details.creditDate());
        // As exact as the database keeps it, so sending the form again gets the same answer.
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var note = save(new CreditNote(organizationId, userId, invoice, details, credit, number, idempotencyKey, hash,
                now));
        audit.record(organizationId, userId, "CREDIT_NOTE_ISSUED", RECORD_TYPE, note.getId(),
                Change.between(Map.of(), note.values()));
        return CreditNoteResponse.from(note);
    }

    /** The number and all details remain, and the invoice is owed again. Voiding cannot be undone. */
    @Transactional
    public CreditNoteResponse voidIt(UUID organizationId, UUID userId, UUID creditNoteId, String reason) {
        lock(organizationId, creditNote(organizationId, creditNoteId).getInvoiceId());
        var voided = creditNotes.voidOnce(organizationId, creditNoteId, userId, reason, clock.instant());
        if (voided == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "CREDIT_NOTE_ALREADY_VOID",
                    "This credit note is already void. Reload the page to see it.");
        }
        var note = creditNote(organizationId, creditNoteId);
        var values = note.values();
        values.put("voidReason", reason);
        audit.record(organizationId, userId, "CREDIT_NOTE_VOIDED", RECORD_TYPE, creditNoteId,
                Change.between(Map.of(), values));
        return CreditNoteResponse.from(note);
    }

    private Credit calculate(UUID organizationId, Invoice invoice, CreditNoteDetails details,
            Map<Integer, BigDecimal> amounts) {
        var owed = outstanding(organizationId, invoice.getId());
        if (owed.signum() == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "NOTHING_OWED",
                    "Nothing is owed on this invoice any more, so it cannot be credited.");
        }
        var left = remaining(organizationId, invoice);
        for (int i = 0; i < details.lines().size(); i++) {
            var number = details.lines().get(i).lineNumber();
            var line = left.lines().stream().filter(l -> l.line().getPosition() == number).findFirst();
            if (line.isEmpty()) {
                throw ApiException.invalidField(CreditNoteDetails.path(i, "lineNumber"),
                        "Nothing is left to credit on this line.");
            }
            if (amounts.get(number).compareTo(line.get().taxable()) > 0) {
                throw ApiException.invalidField(CreditNoteDetails.path(i, "amount"),
                        "Only ₹" + line.get().taxable() + " before tax is left on this line.");
            }
        }
        var credit = calculation.credit(left, amounts);
        if (credit.total().compareTo(owed) > 0) {
            throw ApiException.invalidField("lines", "This comes to ₹" + credit.total() + " with tax, but only ₹" + owed
                    + " is still owed on this invoice.");
        }
        return credit;
    }

    private Credit remaining(UUID organizationId, Invoice invoice) {
        return calculation.remaining(invoice,
                creditNotes.findByOrganizationIdAndInvoiceIdAndVoidedAtIsNull(organizationId, invoice.getId()));
    }

    private BigDecimal outstanding(UUID organizationId, UUID invoiceId) {
        return new BigDecimal(balances.balance(organizationId, invoiceId).outstanding());
    }

    private Invoice find(UUID organizationId, UUID invoiceId) {
        return invoices.findByOrganizationIdAndId(organizationId, invoiceId).orElseThrow(InvoiceRepository::notFound);
    }

    private Invoice lock(UUID organizationId, UUID invoiceId) {
        return invoices.findAndLock(organizationId, invoiceId).orElseThrow(InvoiceRepository::notFound);
    }

    private static Invoice issued(Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_ISSUED",
                    "Only an issued invoice can be credited. Reload the page to see its status.");
        }
        return invoice;
    }

    private CreditNote creditNote(UUID organizationId, UUID creditNoteId) {
        return creditNotes.findByOrganizationIdAndId(organizationId, creditNoteId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This credit note does not exist."));
    }

    /** One key for two different invoices can meet here. */
    private CreditNote save(CreditNote note) {
        try {
            return creditNotes.saveAndFlush(note);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_credit_notes_idempotency_key")) {
                throw keyAlreadyUsed();
            }
            throw e;
        }
    }

    private static ApiException keyAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_USED", "This form has already issued a credit "
                + "note with other details. Check the credit notes of the invoice before trying again.");
    }
}
