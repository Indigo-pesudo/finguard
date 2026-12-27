package com.finguard.invoicing.internal;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface InvoiceRepository extends Repository<Invoice, UUID> {

    Invoice saveAndFlush(Invoice invoice);

    void flush();

    void delete(Invoice invoice);

    Optional<Invoice> findByOrganizationIdAndId(UUID organizationId, UUID id);

    /** Newest first: these IDs start with the time they were created. */
    Slice<Invoice> findByOrganizationIdOrderByIdDesc(UUID organizationId, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Invoice i WHERE i.organizationId = :organizationId AND i.id = :id")
    Optional<Invoice> findAndLock(UUID organizationId, UUID id);
}
