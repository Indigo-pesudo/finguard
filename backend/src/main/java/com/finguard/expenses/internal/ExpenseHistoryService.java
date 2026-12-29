package com.finguard.expenses.internal;

import com.finguard.expenses.ExpenseHistory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Plain SQL, because loading every expense as an entity would be slow. */
@Service
class ExpenseHistoryService implements ExpenseHistory {

    private final JdbcClient jdbc;

    ExpenseHistoryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PastExpense> since(UUID organizationId, LocalDate from) {
        return jdbc.sql("""
                SELECT e.id, e.category_id, c.name AS category_name, e.vendor_id, v.name AS vendor_name,
                    e.description, e.amount, e.expense_date
                FROM expenses e
                JOIN expense_categories c ON c.organization_id = e.organization_id AND c.id = e.category_id
                LEFT JOIN contacts v ON v.organization_id = e.organization_id AND v.id = e.vendor_id
                WHERE e.organization_id = :organizationId AND e.expense_date >= :from AND e.voided_at IS NULL
                ORDER BY e.expense_date, e.created_at, e.id""")
                .param("organizationId", organizationId).param("from", from)
                .query((row, n) -> new PastExpense(row.getObject("id", UUID.class),
                        row.getObject("category_id", UUID.class), row.getString("category_name"),
                        row.getObject("vendor_id", UUID.class), row.getString("vendor_name"),
                        row.getString("description"), row.getBigDecimal("amount"),
                        row.getObject("expense_date", LocalDate.class)))
                .list();
    }

    @Override
    public List<UnpaidExpense> unpaid(UUID organizationId) {
        return jdbc.sql("""
                SELECT e.id, e.category_id, e.amount, e.due_date, e.recurring_expense_id IS NOT NULL AS recurring
                FROM expenses e
                WHERE e.organization_id = :organizationId AND e.voided_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM expense_payments p WHERE p.organization_id = :organizationId
                      AND p.expense_id = e.id AND p.reversed_at IS NULL)
                ORDER BY e.due_date, e.id""")
                .param("organizationId", organizationId)
                .query((row, n) -> new UnpaidExpense(row.getObject("id", UUID.class),
                        row.getObject("category_id", UUID.class), row.getBigDecimal("amount"),
                        row.getObject("due_date", LocalDate.class), row.getBoolean("recurring")))
                .list();
    }

    @Override
    public List<MonthOfPayments> paidByMonth(UUID organizationId, LocalDate from) {
        return jdbc.sql("""
                SELECT c.id, c.name, date_trunc('month', p.paid_on)::date AS month, sum(p.amount) AS amount
                FROM expense_payments p
                JOIN expenses e ON e.organization_id = p.organization_id AND e.id = p.expense_id
                JOIN expense_categories c ON c.organization_id = e.organization_id AND c.id = e.category_id
                WHERE p.organization_id = :organizationId AND p.paid_on >= :from AND p.reversed_at IS NULL
                  AND e.recurring_expense_id IS NULL
                GROUP BY c.id, c.name, month
                ORDER BY lower(c.name), month""")
                .param("organizationId", organizationId).param("from", from.withDayOfMonth(1))
                .query((row, n) -> new MonthOfPayments(row.getObject("id", UUID.class), row.getString("name"),
                        YearMonth.from(row.getObject("month", LocalDate.class)), row.getBigDecimal("amount")))
                .list();
    }

    @Override
    public @Nullable LocalDate firstPaidOn(UUID organizationId) {
        return jdbc.sql("""
                SELECT paid_on FROM expense_payments WHERE organization_id = :organizationId AND reversed_at IS NULL
                ORDER BY paid_on LIMIT 1""")
                .param("organizationId", organizationId).query(LocalDate.class).optional().orElse(null);
    }

    @Override
    public BigDecimal paidAfter(UUID organizationId, LocalDate date) {
        return jdbc.sql("""
                SELECT COALESCE(sum(amount), 0.00) FROM expense_payments
                WHERE organization_id = :organizationId AND paid_on > :date AND reversed_at IS NULL""")
                .param("organizationId", organizationId).param("date", date).query(BigDecimal.class).single();
    }
}
