package com.finguard.invoicing.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface PaymentRepository extends Repository<Payment, UUID> {

    Payment saveAndFlush(Payment payment);

    Optional<Payment> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<Payment> findByOrganizationIdAndIdempotencyKey(UUID organizationId, UUID idempotencyKey);

    Slice<Payment> findByOrganizationIdOrderByPaidOnDescIdDesc(UUID organizationId, Pageable page);

    @Query("""
            SELECT p FROM Payment p JOIN p.allocations a
            WHERE p.organizationId = :organizationId AND a.invoiceId = :invoiceId
            ORDER BY p.paidOn DESC, p.id DESC""")
    Slice<Payment> findByInvoice(UUID organizationId, UUID invoiceId, Pageable page);
}
