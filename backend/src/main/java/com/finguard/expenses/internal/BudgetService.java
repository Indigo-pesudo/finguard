package com.finguard.expenses.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.expenses.BudgetUse;
import com.finguard.expenses.Budgets;
import com.finguard.expenses.internal.BudgetMonth.CategoryBudget;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BudgetService implements Budgets {

    private final JdbcClient jdbc;
    private final ExpenseCategoryRepository categories;
    private final AuditLog audit;
    private final Clock clock;

    BudgetService(JdbcClient jdbc, ExpenseCategoryRepository categories, AuditLog audit, Clock clock) {
        this.jdbc = jdbc;
        this.categories = categories;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public List<BudgetUse> use(UUID organizationId, YearMonth from, YearMonth to) {
        return jdbc.sql("""
                SELECT m.month::date AS month, c.id, c.name, c.archived_at IS NOT NULL AS archived,
                    b.amount AS monthly_limit, s.spent
                FROM generate_series(CAST(:from AS timestamp), CAST(:to AS timestamp), interval '1 month') AS m (month)
                CROSS JOIN expense_categories c
                LEFT JOIN LATERAL (
                    SELECT amount FROM budgets
                    WHERE organization_id = :organizationId AND category_id = c.id AND first_month <= m.month
                    ORDER BY first_month DESC LIMIT 1
                ) b ON true
                CROSS JOIN LATERAL (
                    SELECT COALESCE(sum(e.amount), 0.00) AS spent FROM expenses e
                    WHERE e.organization_id = :organizationId AND e.category_id = c.id AND e.voided_at IS NULL
                      AND e.expense_date >= m.month AND e.expense_date < m.month + interval '1 month'
                ) s
                WHERE c.organization_id = :organizationId
                ORDER BY m.month, archived, lower(c.name)""")
                .param("organizationId", organizationId).param("from", from.atDay(1)).param("to", to.atDay(1))
                .query((row, n) -> new BudgetUse(YearMonth.from(row.getObject("month", LocalDate.class)),
                        row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("archived"),
                        row.getBigDecimal("monthly_limit"), row.getBigDecimal("spent")))
                .list();
    }

    /** Archived categories only when they have a limit or cost something in this month. */
    @Transactional(readOnly = true)
    public BudgetMonth month(UUID organizationId, LocalDate anyDay) {
        BusinessDates.check("month", anyDay);
        var month = YearMonth.from(anyDay);
        return new BudgetMonth(month.atDay(1), month.isBefore(currentMonth()),
                use(organizationId, month, month).stream()
                        .filter(use -> !use.archived() || use.limit() != null || use.spent().signum() > 0)
                        .map(CategoryBudget::from).toList());
    }

    /**
     * Applies from the chosen month on, and replaces what was planned for later months. Months that are over keep their
     * limit.
     */
    @Transactional
    public BudgetMonth set(UUID organizationId, UUID userId, UUID categoryId, BudgetRequest request) {
        // Locked, so two changes at once follow each other.
        var category = categories.findAndLock(organizationId, categoryId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This category does not exist."));
        request.check(currentMonth());
        var amount = request.money();
        if (category.isArchived() && amount != null) {
            throw new ApiException(HttpStatus.CONFLICT, "CATEGORY_ARCHIVED",
                    "This category is archived. Restore it to set a limit.");
        }
        var month = request.month().withDayOfMonth(1);
        var before = limit(organizationId, categoryId, month);
        jdbc.sql("""
                DELETE FROM budgets
                WHERE organization_id = :organizationId AND category_id = :categoryId AND first_month >= :month""")
                .param("organizationId", organizationId).param("categoryId", categoryId).param("month", month)
                .update();
        // No row is needed if the months before already have the same limit.
        if (!Objects.equals(limit(organizationId, categoryId, month), amount)) {
            jdbc.sql("""
                    INSERT INTO budgets (organization_id, category_id, first_month, amount)
                    VALUES (:organizationId, :categoryId, :month, CAST(:amount AS numeric))""")
                    .param("organizationId", organizationId).param("categoryId", categoryId).param("month", month)
                    .param("amount", amount).update();
        }
        var changes = new LinkedHashMap<String, Change>();
        changes.put("category", new Change(category.getName(), category.getName()));
        changes.put("budget", new Change(text(before), text(amount)));
        changes.put("budgetFrom", new Change(null, month.toString()));
        audit.record(organizationId, userId, "BUDGET_CHANGED", "EXPENSE_CATEGORY", categoryId, changes);
        return month(organizationId, month);
    }

    private @Nullable BigDecimal limit(UUID organizationId, UUID categoryId, LocalDate month) {
        // A list, because the amount itself can be null.
        var found = jdbc.sql("""
                SELECT amount FROM budgets
                WHERE organization_id = :organizationId AND category_id = :categoryId AND first_month <= :month
                ORDER BY first_month DESC LIMIT 1""")
                .param("organizationId", organizationId).param("categoryId", categoryId).param("month", month)
                .query((row, n) -> Optional.ofNullable(row.getBigDecimal("amount"))).list();
        return found.isEmpty() ? null : found.getFirst().orElse(null);
    }

    private static @Nullable String text(@Nullable BigDecimal amount) {
        return amount == null ? null : amount.toString();
    }

    private YearMonth currentMonth() {
        return YearMonth.from(BusinessDates.today(clock));
    }
}
