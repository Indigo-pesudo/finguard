package com.finguard.expenses.internal;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface RecurringExpenseRepository extends Repository<RecurringExpense, UUID> {

    RecurringExpense saveAndFlush(RecurringExpense recurring);

    void flush();

    @Query("""
            SELECT r FROM RecurringExpense r JOIN FETCH r.category WHERE r.organizationId = :organizationId
            ORDER BY lower(r.description), r.id""")
    List<RecurringExpense> findAll(UUID organizationId);

    Optional<RecurringExpense> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<RecurringExpense> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /** Also held while an expense is linked, so two bills cannot take the same month at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RecurringExpense r WHERE r.organizationId = :organizationId AND r.id = :id")
    Optional<RecurringExpense> findAndLock(UUID organizationId, UUID id);
}
