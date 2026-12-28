package com.finguard.invoicing.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Says that a payment was recorded wrongly or failed. The payment itself stays as it was. */
@Entity
@Immutable
@Table(name = "payment_reversals")
class PaymentReversal {

    @Id
    private UUID paymentId;

    private UUID organizationId;
    private String reason;
    private UUID reversedBy;
    private Instant reversedAt;

    protected PaymentReversal() {
        // Required by JPA.
    }

    PaymentReversal(UUID organizationId, UUID paymentId, String reason, UUID reversedBy, Instant reversedAt) {
        this.organizationId = organizationId;
        this.paymentId = paymentId;
        this.reason = reason;
        this.reversedBy = reversedBy;
        this.reversedAt = reversedAt;
    }

    UUID getPaymentId() {
        return paymentId;
    }

    String getReason() {
        return reason;
    }

    Instant getReversedAt() {
        return reversedAt;
    }
}
