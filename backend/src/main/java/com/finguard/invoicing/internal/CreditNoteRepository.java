package com.finguard.invoicing.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface CreditNoteRepository extends Repository<CreditNote, UUID> {

    CreditNote saveAndFlush(CreditNote creditNote);

    Optional<CreditNote> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<CreditNote> findByOrganizationIdAndIdempotencyKey(UUID organizationId, UUID idempotencyKey);

    List<CreditNote> findByOrganizationIdAndInvoiceIdOrderByIdDesc(UUID organizationId, UUID invoiceId);

    List<CreditNote> findByOrganizationIdAndInvoiceIdAndVoidedAtIsNull(UUID organizationId, UUID invoiceId);

    /** Returns 0 when it is already void. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CreditNote c SET c.voidedAt = :now, c.voidedBy = :userId, c.voidReason = :reason
            WHERE c.organizationId = :organizationId AND c.id = :id AND c.voidedAt IS NULL""")
    int voidOnce(UUID organizationId, UUID id, UUID userId, String reason, Instant now);
}
