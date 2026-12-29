package com.finguard.expenses.internal;

import com.finguard.shared.BusinessDates;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** A cost that comes back, such as rent. It is only a plan: the bills are ordinary expenses that link to it. */
@Entity
@Table(name = "recurring_expenses")
class RecurringExpense {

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

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private Frequency frequency;

    private LocalDate firstDueOn;
    private LocalDate endsOn;

    @Version
    private long version;

    private UUID createdBy;
    private Instant createdAt;
    private Instant updatedAt;

    protected RecurringExpense() {
        // Required by JPA.
    }

    RecurringExpense(UUID organizationId, UUID userId, RecurringExpenseDetails details, ExpenseCategory category,
            Instant now) {
        this.organizationId = organizationId;
        this.createdBy = userId;
        this.createdAt = now;
        this.updatedAt = now;
        apply(details, category);
    }

    void apply(RecurringExpenseDetails details, ExpenseCategory category) {
        this.category = category;
        this.vendorId = details.vendorId();
        this.description = details.description();
        this.amount = details.money();
        this.frequency = details.frequency();
        this.firstDueOn = details.firstDueOn();
        this.endsOn = details.endsOn();
    }

    void touch(Instant now) {
        updatedAt = now;
    }

    /**
     * Whether a bill can be for this month. Before the first due date every month is fine, because earlier bills
     * can have followed another rhythm.
     */
    boolean canHaveBillFor(YearMonth month) {
        var months = ChronoUnit.MONTHS.between(YearMonth.from(firstDueOn), month);
        return months < 0 || (months % frequency.months() == 0 && !isAfterEnd(firstDueOn.plusMonths(months)));
    }

    /** The first due date from {@code today} whose month is not in {@code recorded}. Null when nothing more is due. */
    @Nullable LocalDate nextDueOn(LocalDate today, Set<YearMonth> recorded) {
        return dueDates(BusinessDates.LAST_DAY, recorded).filter(due -> !due.isBefore(today)).findFirst().orElse(null);
    }

    /** All due dates up to {@code until} whose month is not in {@code recorded}, also those that have passed. */
    Stream<LocalDate> dueDates(LocalDate until, Set<YearMonth> recorded) {
        // Always counted from the first date: 31 January, 28 February, 31 March.
        return Stream.iterate(0, months -> months + frequency.months()).map(firstDueOn::plusMonths)
                .takeWhile(due -> !isAfterEnd(due) && !due.isAfter(until))
                .filter(due -> !recorded.contains(YearMonth.from(due)));
    }

    private boolean isAfterEnd(LocalDate due) {
        return endsOn != null && due.isAfter(endsOn);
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

    Frequency getFrequency() {
        return frequency;
    }

    LocalDate getFirstDueOn() {
        return firstDueOn;
    }

    LocalDate getEndsOn() {
        return endsOn;
    }

    long getVersion() {
        return version;
    }
}
