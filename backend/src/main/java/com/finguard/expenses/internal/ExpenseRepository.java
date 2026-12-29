package com.finguard.expenses.internal;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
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

    /** The bill of a recurring expense for one month. There is at most one. */
    @Query("""
            SELECT e FROM Expense e WHERE e.organizationId = :organizationId
              AND e.recurringExpenseId = :recurringExpenseId AND e.recurringPeriod = :period AND e.voidedAt IS NULL""")
    Optional<Expense> findBill(UUID organizationId, UUID recurringExpenseId, LocalDate period);

    /** Months from {@code from} that already have a bill. */
    @Query("""
            SELECT new com.finguard.expenses.internal.ExpenseRepository$RecordedPeriod(
                e.recurringExpenseId, e.recurringPeriod)
            FROM Expense e
            WHERE e.organizationId = :organizationId AND e.recurringPeriod >= :from AND e.voidedAt IS NULL""")
    List<RecordedPeriod> findRecordedPeriods(UUID organizationId, LocalDate from);

    record RecordedPeriod(UUID recurringExpenseId, LocalDate period) {
    }

    /** Newest first, without void ones. */
    @Query("""
            SELECT e FROM Expense e JOIN FETCH e.category
            WHERE e.organizationId = :organizationId AND e.recurringExpenseId = :recurringExpenseId
              AND e.expenseDate >= :from AND e.voidedAt IS NULL
            ORDER BY e.recurringPeriod DESC""")
    List<Expense> findLinked(UUID organizationId, UUID recurringExpenseId, LocalDate from);

    /** Newest first, without void ones. */
    @Query("""
            SELECT e FROM Expense e JOIN FETCH e.category c
            WHERE e.organizationId = :organizationId AND c.id = :categoryId AND e.recurringExpenseId IS NULL
              AND e.expenseDate >= :from AND e.voidedAt IS NULL
            ORDER BY e.expenseDate DESC, e.id DESC""")
    List<Expense> findUnlinked(UUID organizationId, UUID categoryId, LocalDate from);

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
