package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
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

    /** Newest first: these IDs start with the time they were created. */
    Slice<Invoice> findByOrganizationIdOrderByIdDesc(UUID organizationId, Pageable page);

    Slice<Invoice> findByOrganizationIdAndStatusOrderByIdDesc(UUID organizationId, InvoiceStatus status,
            Pageable page);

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
