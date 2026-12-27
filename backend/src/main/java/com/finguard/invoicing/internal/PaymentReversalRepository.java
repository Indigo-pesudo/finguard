package com.finguard.invoicing.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface PaymentReversalRepository extends Repository<PaymentReversal, UUID> {

    PaymentReversal saveAndFlush(PaymentReversal reversal);

    List<PaymentReversal> findByOrganizationIdAndPaymentIdIn(UUID organizationId, Collection<UUID> paymentIds);
}
