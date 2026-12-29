package com.finguard.contacts.internal;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Every method needs the business ID. This extends the bare Repository type on purpose:
 * JpaRepository would add findById and findAll, which ignore the business.
 */
interface ContactRepository extends Repository<Contact, UUID> {

    Contact saveAndFlush(Contact contact);

    void flush();

    Optional<Contact> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Contact> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    List<Contact> findByOrganizationId(UUID organizationId);

    /** Makes changes to one contact wait for each other until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contact c WHERE c.organizationId = :organizationId AND c.id = :id")
    Optional<Contact> findAndLock(UUID organizationId, UUID id);

    /** {@code pattern} is a LIKE pattern in which "!" escapes special characters. */
    @Query("""
            SELECT c FROM Contact c
            WHERE c.organizationId = :organizationId
              AND ((:archived = true AND c.archivedAt IS NOT NULL) OR (:archived = false AND c.archivedAt IS NULL))
              AND (:customersOnly = false OR c.customer = true)
              AND (:vendorsOnly = false OR c.vendor = true)
              AND lower(c.name) LIKE lower(:pattern) ESCAPE '!'
            ORDER BY lower(c.name), c.id""")
    Slice<Contact> search(UUID organizationId, boolean archived, boolean customersOnly, boolean vendorsOnly,
            String pattern, Pageable page);
}
