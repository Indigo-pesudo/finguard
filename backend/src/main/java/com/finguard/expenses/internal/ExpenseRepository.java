package com.finguard.expenses.internal;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface ExpenseRepository extends Repository<Expense, UUID> {

    Expense saveAndFlush(Expense expense);

    void flush();

    Optional<Expense> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<Expense> findByOrganizationIdAndIdempotencyKey(UUID organizationId, UUID idempotencyKey);

    /** Makes changes to one expense wait for each other until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Expense e WHERE e.organizationId = :organizationId AND e.id = :id")
    Optional<Expense> findAndLock(UUID organizationId, UUID id);

    /** {@code filter} is "ALL" or an ExpenseFilter. The same rules as in ExpenseResponse. Newest first. */
    @Query("""
            SELECT e FROM Expense e JOIN FETCH e.category
            WHERE e.organizationId = :organizationId
              AND (:filter = 'ALL'
                OR (:filter = 'VOID' AND e.voidedAt IS NOT NULL)
                OR (:filter = 'PAID' AND e.voidedAt IS NULL AND EXISTS (
                    SELECT 1 FROM ExpensePayment p WHERE p.expenseId = e.id AND p.reversedAt IS NULL))
                OR ((:filter = 'UNPAID' OR (:filter = 'OVERDUE' AND e.dueDate < :today)) AND e.voidedAt IS NULL
                    AND NOT EXISTS (
                        SELECT 1 FROM ExpensePayment p WHERE p.expenseId = e.id AND p.reversedAt IS NULL)))
            ORDER BY e.expenseDate DESC, e.id DESC""")
    Slice<Expense> search(UUID organizationId, String filter, LocalDate today, Pageable page);
}
