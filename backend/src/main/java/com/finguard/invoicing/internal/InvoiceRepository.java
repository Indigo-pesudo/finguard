package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.http.HttpStatus;

/** Every method needs the business ID, as in ContactRepository. */
interface InvoiceRepository extends Repository<Invoice, UUID> {

    Invoice saveAndFlush(Invoice invoice);

    void flush();

    void delete(Invoice invoice);

    Optional<Invoice> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Invoice> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /** Uses the balance view, so the list and the balance on each invoice always agree. Newest first. */
    @Query(nativeQuery = true, value = """
            SELECT i.* FROM invoices i LEFT JOIN invoice_balances b ON b.invoice_id = i.id
            WHERE i.organization_id = :organizationId
              AND (CAST(:customerId AS uuid) IS NULL OR i.customer_id = CAST(:customerId AS uuid))
              AND CASE CAST(:filter AS text)
                    WHEN 'ALL' THEN true
                    WHEN 'OUTSTANDING' THEN b.outstanding > 0
                    WHEN 'UNPAID' THEN b.outstanding > 0 AND b.received + b.deducted = 0
                    WHEN 'PARTLY_PAID' THEN b.outstanding > 0 AND b.received + b.deducted > 0
                    WHEN 'PAID' THEN b.outstanding = 0 AND (b.received + b.deducted > 0 OR b.credited = 0)
                    WHEN 'CREDITED' THEN b.outstanding = 0 AND b.received + b.deducted = 0 AND b.credited > 0
                    WHEN 'OVERDUE' THEN b.outstanding > 0 AND b.due_date < :today
                    ELSE i.status = CAST(:filter AS text)
                  END
            ORDER BY i.id DESC""")
    Slice<Invoice> search(UUID organizationId, String filter, @Nullable UUID customerId, LocalDate today,
            Pageable page);

    /** In a fixed order, so two payments for the same invoices cannot block each other forever. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Invoice i WHERE i.organizationId = :organizationId AND i.id IN :ids ORDER BY i.id")
    List<Invoice> findAndLockAll(UUID organizationId, Collection<UUID> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Invoice i WHERE i.organizationId = :organizationId AND i.id = :id")
    Optional<Invoice> findAndLock(UUID organizationId, UUID id);

    /** {@code expectedVersion} is the version the user was looking at, so no one's edit is lost unseen. */
    default Invoice lockDraft(UUID organizationId, UUID id, long expectedVersion) {
        return lock(organizationId, id, expectedVersion, InvoiceStatus.DRAFT, "INVOICE_NOT_DRAFT",
                "This invoice has already been issued, so it cannot be changed. Reload the page to see it.");
    }

    default Invoice lockIssued(UUID organizationId, UUID id, long expectedVersion) {
        return lock(organizationId, id, expectedVersion, InvoiceStatus.ISSUED, "INVOICE_NOT_ISSUED",
                "Only an issued invoice can be voided. Reload the page to see its status.");
    }

    private Invoice lock(UUID organizationId, UUID id, long expectedVersion, InvoiceStatus expected, String code,
            String detail) {
        var invoice = findAndLock(organizationId, id).orElseThrow(InvoiceRepository::notFound);
        if (invoice.getStatus() != expected) {
            throw new ApiException(HttpStatus.CONFLICT, code, detail);
        }
        if (invoice.getVersion() != expectedVersion) {
            throw ApiException.changedBySomeoneElse();
        }
        return invoice;
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This invoice does not exist.");
    }
}
