package com.finguard.invoicing.internal;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface TaxRateRepository extends Repository<TaxRate, UUID> {

    TaxRate saveAndFlush(TaxRate rate);

    void flush();

    /** Rates in use first. */
    @Query("""
            SELECT r FROM TaxRate r WHERE r.organizationId = :organizationId
            ORDER BY CASE WHEN r.retiredAt IS NULL THEN 0 ELSE 1 END, lower(r.name), r.effectiveFrom, r.id""")
    List<TaxRate> findAll(UUID organizationId);

    List<TaxRate> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TaxRate r WHERE r.organizationId = :organizationId AND r.id = :id")
    Optional<TaxRate> findAndLock(UUID organizationId, UUID id);
}
