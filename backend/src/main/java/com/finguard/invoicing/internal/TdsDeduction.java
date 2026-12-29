package com.finguard.invoicing.internal;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** Tax that a customer deducted. Permanent: reversing it is the only change, and the database refuses any other. */
@Entity
@Table(name = "tds_deductions")
class TdsDeduction {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID customerId;
    private UUID invoiceId;
    private LocalDate deductedOn;
    private BigDecimal amount;
    private UUID paymentId;
    private UUID idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;

    private UUID recordedBy;
    private Instant recordedAt;
    private Instant reversedAt;
    private UUID reversedBy;
    private String reversalReason;

    /** Always one. A list for the same reason as in CreditNote. */
    @OneToMany(mappedBy = "tdsDeduction", cascade = CascadeType.PERSIST)
    private List<SettlementAdjustment> adjustments = new ArrayList<>();

    protected TdsDeduction() {
        // Required by JPA.
    }

    private TdsDeduction(UUID organizationId, UUID customerId, UUID invoiceId, LocalDate deductedOn,
            BigDecimal amount, UUID userId, Instant now) {
        this.organizationId = organizationId;
        this.customerId = customerId;
        this.invoiceId = invoiceId;
        this.deductedOn = deductedOn;
        this.amount = amount;
        recordedBy = userId;
        recordedAt = now;
        adjustments.add(new SettlementAdjustment(this, organizationId, customerId, invoiceId, amount));
    }

    static TdsDeduction withPayment(UUID organizationId, UUID userId, Payment payment, UUID invoiceId,
            BigDecimal amount, Instant now) {
        var tds = new TdsDeduction(organizationId, payment.getCustomerId(), invoiceId, payment.getPaidOn(), amount,
                userId, now);
        tds.paymentId = payment.getId();
        return tds;
    }

    static TdsDeduction alone(UUID organizationId, UUID userId, Invoice invoice, TdsDetails details,
            UUID idempotencyKey, String requestHash, Instant now) {
        var tds = new TdsDeduction(organizationId, invoice.getCustomerId(), invoice.getId(), details.deductedOn(),
                PaymentDetails.money(details.amount()), userId, now);
        tds.idempotencyKey = idempotencyKey;
        tds.requestHash = requestHash;
        return tds;
    }

    UUID getId() {
        return id;
    }

    UUID getCustomerId() {
        return customerId;
    }

    UUID getInvoiceId() {
        return invoiceId;
    }

    LocalDate getDeductedOn() {
        return deductedOn;
    }

    BigDecimal getAmount() {
        return amount;
    }

    UUID getPaymentId() {
        return paymentId;
    }

    String getRequestHash() {
        return requestHash;
    }

    Instant getReversedAt() {
        return reversedAt;
    }

    String getReversalReason() {
        return reversalReason;
    }
}
