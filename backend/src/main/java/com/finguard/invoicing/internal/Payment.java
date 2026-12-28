package com.finguard.invoicing.internal;

import com.finguard.shared.PaymentMethod;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** Never changes after it is saved. */
@Entity
@Immutable
@Table(name = "payments")
class Payment {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID customerId;
    private LocalDate paidOn;
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private PaymentMethod method;

    private String reference;
    private UUID idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;

    private UUID recordedBy;
    private Instant recordedAt;

    @ElementCollection
    @CollectionTable(name = "payment_allocations", joinColumns = @JoinColumn(name = "payment_id"))
    @BatchSize(size = 100)
    private Set<PaymentAllocation> allocations = new HashSet<>();

    protected Payment() {
        // Required by JPA.
    }

    Payment(UUID organizationId, UUID userId, UUID idempotencyKey, PaymentDetails details,
            Collection<PaymentAllocation> allocations, Instant now) {
        this.organizationId = organizationId;
        this.customerId = details.customerId();
        this.paidOn = details.paidOn();
        this.amount = PaymentDetails.money(details.amount());
        this.method = details.method();
        this.reference = details.reference();
        this.idempotencyKey = idempotencyKey;
        this.requestHash = details.hash();
        this.recordedBy = userId;
        this.recordedAt = now;
        this.allocations.addAll(allocations);
    }

    UUID getId() {
        return id;
    }

    UUID getCustomerId() {
        return customerId;
    }

    LocalDate getPaidOn() {
        return paidOn;
    }

    BigDecimal getAmount() {
        return amount;
    }

    PaymentMethod getMethod() {
        return method;
    }

    String getReference() {
        return reference;
    }

    String getRequestHash() {
        return requestHash;
    }

    Set<PaymentAllocation> getAllocations() {
        return allocations;
    }
}
