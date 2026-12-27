package com.finguard.expenses.internal;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface ExpenseCategoryRepository extends Repository<ExpenseCategory, UUID> {

    ExpenseCategory saveAndFlush(ExpenseCategory category);

    void flush();

    /** Categories in use first. */
    @Query("""
            SELECT c FROM ExpenseCategory c WHERE c.organizationId = :organizationId
            ORDER BY CASE WHEN c.archivedAt IS NULL THEN 0 ELSE 1 END, lower(c.name)""")
    List<ExpenseCategory> findAll(UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ExpenseCategory c WHERE c.organizationId = :organizationId AND c.id = :id")
    Optional<ExpenseCategory> findAndLock(UUID organizationId, UUID id);
}
