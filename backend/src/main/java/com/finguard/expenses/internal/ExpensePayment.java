package com.finguard.expenses.internal;

import com.finguard.expenses.internal.ExpenseDetails.ExpensePaymentDetails;
import com.finguard.shared.PaymentMethod;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** Pays one expense in full. Only its reversal can be filled in later, once. */
@Entity
@Table(name = "expense_payments")
class ExpensePayment {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID expenseId;
    private BigDecimal amount;
    private LocalDate paidOn;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private PaymentMethod method;

    private String reference;
    private UUID recordedBy;
    private Instant recordedAt;
    private Instant reversedAt;
    private UUID reversedBy;
    private String reversalReason;

    protected ExpensePayment() {
        // Required by JPA.
    }

    ExpensePayment(UUID organizationId, Expense expense, ExpensePaymentDetails details, UUID userId, Instant now) {
        this.organizationId = organizationId;
        this.expenseId = expense.getId();
        this.amount = expense.getAmount();
        this.paidOn = details.paidOn();
        this.method = details.method();
        this.reference = details.reference();
        this.recordedBy = userId;
        this.recordedAt = now;
    }

    void reverse(UUID userId, String reason, Instant now) {
        reversedAt = now;
        reversedBy = userId;
        reversalReason = reason;
    }

    boolean isActive() {
        return reversedAt == null;
    }

    UUID getExpenseId() {
        return expenseId;
    }

    BigDecimal getAmount() {
        return amount;
    }

    LocalDate getPaidOn() {
        return paidOn;
    }

    PaymentMethod getMethod() {
        return method;
    }

    String getReference() {
        return reference;
    }

    Instant getReversedAt() {
        return reversedAt;
    }

    String getReversalReason() {
        return reversalReason;
    }
}
