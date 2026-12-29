package com.finguard.expenses.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** A bill or other cost. Whether it is paid follows from its payments. */
@Entity
@Table(name = "expenses")
class Expense {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ExpenseCategory category;

    private UUID vendorId;
    private String description;
    private BigDecimal amount;
    private LocalDate expenseDate;
    private LocalDate dueDate;
    private UUID recurringExpenseId;
    private LocalDate recurringPeriod;
    private Instant voidedAt;
    private UUID voidedBy;
    private String voidReason;
    private UUID idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;

    @Version
    private long version;

    private UUID createdBy;
    private Instant createdAt;
    private Instant updatedAt;

    protected Expense() {
        // Required by JPA.
    }

    Expense(UUID organizationId, UUID userId, UUID idempotencyKey, ExpenseDetails details, ExpenseCategory category,
            Instant now) {
        this.organizationId = organizationId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = details.hash();
        this.createdBy = userId;
        this.createdAt = now;
        this.updatedAt = now;
        apply(details, category);
    }

    void apply(ExpenseDetails details, ExpenseCategory category) {
        this.category = category;
        this.vendorId = details.vendorId();
        this.description = details.description();
        this.amount = details.money();
        this.expenseDate = details.expenseDate();
        this.dueDate = details.dueDate();
    }

    /** Both or neither. {@code period} is the first day of the month that the bill is for. */
    void setRecurring(@Nullable UUID recurringExpenseId, @Nullable LocalDate period) {
        this.recurringExpenseId = recurringExpenseId;
        this.recurringPeriod = period;
    }

    void voidExpense(UUID userId, String reason, Instant now) {
        voidedAt = now;
        voidedBy = userId;
        voidReason = reason;
        touch(now);
    }

    /** Raises the version, also when only the payments changed. */
    void touch(Instant now) {
        updatedAt = now;
    }

    UUID getId() {
        return id;
    }

    ExpenseCategory getCategory() {
        return category;
    }

    UUID getVendorId() {
        return vendorId;
    }

    String getDescription() {
        return description;
    }

    BigDecimal getAmount() {
        return amount;
    }

    LocalDate getExpenseDate() {
        return expenseDate;
    }

    LocalDate getDueDate() {
        return dueDate;
    }

    UUID getRecurringExpenseId() {
        return recurringExpenseId;
    }

    LocalDate getRecurringPeriod() {
        return recurringPeriod;
    }

    Instant getVoidedAt() {
        return voidedAt;
    }

    String getVoidReason() {
        return voidReason;
    }

    String getRequestHash() {
        return requestHash;
    }

    long getVersion() {
        return version;
    }
}
