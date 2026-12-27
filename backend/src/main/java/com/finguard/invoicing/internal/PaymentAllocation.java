package com.finguard.invoicing.internal;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.UUID;

/** The part of a payment that pays one invoice. The database checks both links with the two repeated IDs. */
@Embeddable
record PaymentAllocation(UUID organizationId, UUID customerId, UUID invoiceId, BigDecimal amount) {
}
