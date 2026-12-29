package com.finguard.invoicing.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface TdsRepository extends Repository<TdsDeduction, UUID> {

    record CustomerTotal(UUID customerId, BigDecimal total) {
    }

    TdsDeduction saveAndFlush(TdsDeduction deduction);

    Optional<TdsDeduction> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<TdsDeduction> findByOrganizationIdAndIdempotencyKey(UUID organizationId, UUID idempotencyKey);

    List<TdsDeduction> findByOrganizationIdAndInvoiceIdOrderByDeductedOnDescIdDesc(UUID organizationId, UUID invoiceId);

    List<TdsDeduction> findByOrganizationIdAndPaymentIdIn(UUID organizationId, Collection<UUID> paymentIds);

    Slice<TdsDeduction> findByOrganizationIdAndDeductedOnBetweenOrderByDeductedOnDescIdDesc(UUID organizationId,
            LocalDate from, LocalDate to, Pageable page);

    @Query("""
            SELECT new com.finguard.invoicing.internal.TdsRepository$CustomerTotal(t.customerId, sum(t.amount))
            FROM TdsDeduction t
            WHERE t.organizationId = :organizationId AND t.deductedOn BETWEEN :from AND :to AND t.reversedAt IS NULL
            GROUP BY t.customerId""")
    List<CustomerTotal> totals(UUID organizationId, LocalDate from, LocalDate to);

    /** Returns 0 when it is already reversed. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TdsDeduction t SET t.reversedAt = :now, t.reversedBy = :userId, t.reversalReason = :reason
            WHERE t.organizationId = :organizationId AND t.id = :id AND t.reversedAt IS NULL""")
    int reverseOnce(UUID organizationId, UUID id, UUID userId, String reason, Instant now);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE TdsDeduction t SET t.reversedAt = :now, t.reversedBy = :userId, t.reversalReason = :reason
            WHERE t.organizationId = :organizationId AND t.paymentId = :paymentId AND t.reversedAt IS NULL""")
    void reverseWithPayment(UUID organizationId, UUID paymentId, UUID userId, String reason, Instant now);
}
