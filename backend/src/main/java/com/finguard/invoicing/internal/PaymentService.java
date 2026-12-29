package com.finguard.invoicing.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.PaymentResponse.PaidInvoice;
import com.finguard.invoicing.internal.PaymentResponse.PaymentPage;
import com.finguard.invoicing.internal.PaymentResponse.Reversal;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records and reverses payments. Both lock the invoices first, always in the same order, so everything
 * that changes the balance of an invoice waits for its turn.
 */
@Service
class PaymentService {

    static final int PAGE_SIZE = 50;
    private static final String RECORD_TYPE = "PAYMENT";

    private final PaymentRepository payments;
    private final PaymentReversalRepository reversals;
    private final TdsRepository tds;
    private final InvoiceRepository invoices;
    private final PaymentAllocationService allocation;
    private final ContactDirectory contacts;
    private final AuditLog audit;
    private final Clock clock;

    PaymentService(PaymentRepository payments, PaymentReversalRepository reversals, TdsRepository tds,
            InvoiceRepository invoices, PaymentAllocationService allocation, ContactDirectory contacts, AuditLog audit, Clock clock) {
        this.payments = payments;
        this.reversals = reversals;
        this.tds = tds;
        this.invoices = invoices;
        this.allocation = allocation;
        this.contacts = contacts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PaymentPage list(UUID organizationId, @Nullable UUID invoiceId, int page) {
        var request = PageRequest.of(page, PAGE_SIZE);
        var found = invoiceId == null ? payments.findByOrganizationIdOrderByPaidOnDescIdDesc(organizationId, request)
                : payments.findByInvoice(organizationId, invoiceId, request);
        return new PaymentPage(responses(organizationId, found.getContent()), found.hasNext());
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(UUID organizationId, UUID paymentId) {
        return response(organizationId, find(organizationId, paymentId));
    }

    /** Sending the same payment again with the same key returns the first one. */
    @Transactional
    public PaymentResponse record(UUID organizationId, UUID userId, UUID idempotencyKey, PaymentDetails details) {
        details.check(BusinessDates.today(clock));
        var locked = lock(organizationId, details.allocations().stream().map(PaymentDetails.Allocation::invoiceId)
                .toList());
        // Looked up only now: a request sent twice at once has waited here for the first one to finish.
        var earlier = payments.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!earlier.get().getRequestHash().equals(details.hash())) {
                throw keyAlreadyUsed();
            }
            return response(organizationId, earlier.get());
        }
        var split = allocation.allocate(organizationId, details, locked);
        var payment = save(new Payment(organizationId, userId, idempotencyKey, details, split, clock.instant()));
        details.allocations().stream().filter(a -> a.deducted().signum() > 0).forEach(a -> tds.saveAndFlush(
                TdsDeduction.withPayment(organizationId, userId, payment, a.invoiceId(), a.deducted(),
                        clock.instant())));
        var response = response(organizationId, payment);
        audit.record(organizationId, userId, "PAYMENT_RECORDED", RECORD_TYPE, payment.getId(),
                Change.between(Map.of(), values(response)));
        return response;
    }

    /** Always the whole payment, with the TDS entered with it. The invoices are owed again. */
    @Transactional
    public PaymentResponse reverse(UUID organizationId, UUID userId, UUID paymentId, String reason) {
        var payment = find(organizationId, paymentId);
        lock(organizationId, payment.getAllocations().stream().map(PaymentAllocation::invoiceId).toList());
        if (!reversals.findByOrganizationIdAndPaymentIdIn(organizationId, List.of(paymentId)).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_ALREADY_REVERSED",
                    "This payment has already been reversed. Reload the page to see it.");
        }
        var now = clock.instant();
        reversals.saveAndFlush(new PaymentReversal(organizationId, paymentId, reason, userId, now));
        tds.reverseWithPayment(organizationId, paymentId, userId, reason, now);
        var response = response(organizationId, payment);
        var values = values(response);
        values.put("reversalReason", reason);
        audit.record(organizationId, userId, "PAYMENT_REVERSED", RECORD_TYPE, paymentId,
                Change.between(Map.of(), values));
        return response;
    }

    private Map<UUID, Invoice> lock(UUID organizationId, List<UUID> invoiceIds) {
        return invoices.findAndLockAll(organizationId, invoiceIds).stream()
                .collect(Collectors.toMap(Invoice::getId, Function.identity()));
    }

    /** Two different payments with one key can meet here when they pay different invoices. */
    private Payment save(Payment payment) {
        try {
            return payments.saveAndFlush(payment);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_payments_idempotency_key")) {
                throw keyAlreadyUsed();
            }
            throw e;
        }
    }

    private static ApiException keyAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_USED",
                "This form has already recorded a payment with other details. Check the payments before trying again.");
    }

    private Payment find(UUID organizationId, UUID paymentId) {
        return payments.findByOrganizationIdAndId(organizationId, paymentId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This payment does not exist."));
    }

    private PaymentResponse response(UUID organizationId, Payment payment) {
        return responses(organizationId, List.of(payment)).getFirst();
    }

    private List<PaymentResponse> responses(UUID organizationId, List<Payment> found) {
        var names = contacts.find(organizationId, found.stream().map(Payment::getCustomerId).distinct().toList())
                .stream().collect(Collectors.toMap(ContactSummary::id, ContactSummary::name));
        var invoiceIds = found.stream().flatMap(p -> p.getAllocations().stream()).map(PaymentAllocation::invoiceId)
                .distinct().toList();
        var numbers = invoices.findByOrganizationIdAndIdIn(organizationId, invoiceIds).stream()
                .collect(Collectors.toMap(Invoice::getId, Invoice::getInvoiceNumber));
        var reversed = reversals
                .findByOrganizationIdAndPaymentIdIn(organizationId, found.stream().map(Payment::getId).toList())
                .stream().collect(Collectors.toMap(PaymentReversal::getPaymentId,
                        r -> new Reversal(r.getReversedAt(), r.getReason())));
        var deducted = tds
                .findByOrganizationIdAndPaymentIdIn(organizationId, found.stream().map(Payment::getId).toList())
                .stream().collect(Collectors.toMap(t -> List.of(t.getPaymentId(), t.getInvoiceId()),
                        t -> t.getAmount().toString()));
        return found.stream().map(p -> new PaymentResponse(p.getId(), p.getCustomerId(), names.get(p.getCustomerId()),
                p.getPaidOn(), p.getAmount().toString(), p.getMethod(), p.getReference(),
                p.getAllocations().stream()
                        .map(a -> new PaidInvoice(a.invoiceId(), numbers.get(a.invoiceId()), a.amount().toString(),
                                deducted.get(List.of(p.getId(), a.invoiceId()))))
                        .sorted(Comparator.comparing(PaidInvoice::invoiceNumber)).toList(),
                reversed.get(p.getId()))).toList();
    }

    private static Map<String, Object> values(PaymentResponse payment) {
        var values = new LinkedHashMap<String, Object>();
        values.put("customerName", payment.customerName());
        values.put("amount", payment.amount());
        values.put("paidOn", payment.paidOn().toString());
        values.put("method", payment.method().name());
        values.put("reference", payment.reference());
        values.put("paidInvoices", payment.invoices().stream().map(i -> i.invoiceNumber() + ": ₹" + i.amount()
                        + (i.tds() == null ? "" : " and ₹" + i.tds() + " TDS"))
                .collect(Collectors.joining("\n")));
        return values;
    }
}
