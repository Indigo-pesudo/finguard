package com.finguard.expenses.internal;

import com.finguard.expenses.ExpenseHistory;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** One statement, because loading every expense as an entity would be slow. */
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
}
