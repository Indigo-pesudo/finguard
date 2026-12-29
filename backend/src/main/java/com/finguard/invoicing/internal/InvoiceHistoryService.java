package com.finguard.invoicing.internal;

import com.finguard.invoicing.InvoiceHistory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Uses the view invoice_balances, which defines what is still owed. */
@Service
class InvoiceHistoryService implements InvoiceHistory {

    private final JdbcClient jdbc;

    InvoiceHistoryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OverdueInvoice> overdue(UUID organizationId, LocalDate today) {
        return jdbc.sql("""
                SELECT i.id, i.invoice_number, c.name, b.due_date, b.outstanding
                FROM invoice_balances b
                JOIN invoices i ON i.organization_id = b.organization_id AND i.id = b.invoice_id
                JOIN contacts c ON c.organization_id = i.organization_id AND c.id = i.customer_id
                WHERE b.organization_id = :organizationId AND b.outstanding > 0 AND b.due_date < :today
                ORDER BY b.due_date, i.id""")
                .param("organizationId", organizationId).param("today", today)
                .query((row, n) -> new OverdueInvoice(row.getObject("id", UUID.class),
                        row.getString("invoice_number"), row.getString("name"),
                        row.getObject("due_date", LocalDate.class), row.getBigDecimal("outstanding")))
                .list();
    }

    @Override
    public List<OpenInvoice> open(UUID organizationId) {
        return jdbc.sql("""
                SELECT i.id, i.invoice_number, c.id AS customer_id, c.name, b.due_date, b.outstanding
                FROM invoice_balances b
                JOIN invoices i ON i.organization_id = b.organization_id AND i.id = b.invoice_id
                JOIN contacts c ON c.organization_id = i.organization_id AND c.id = i.customer_id
                WHERE b.organization_id = :organizationId AND b.outstanding > 0
                ORDER BY b.due_date, i.id""")
                .param("organizationId", organizationId)
                .query((row, n) -> new OpenInvoice(row.getObject("id", UUID.class), row.getString("invoice_number"),
                        row.getObject("customer_id", UUID.class), row.getString("name"),
                        row.getObject("due_date", LocalDate.class), row.getBigDecimal("outstanding")))
                .list();
    }

    @Override
    public BigDecimal receivedAfter(UUID organizationId, LocalDate date) {
        return jdbc.sql("""
                SELECT COALESCE(sum(p.amount), 0.00) FROM payments p
                WHERE p.organization_id = :organizationId AND p.paid_on > :date
                  AND NOT EXISTS (SELECT 1 FROM payment_reversals r
                      WHERE r.organization_id = :organizationId AND r.payment_id = p.id)""")
                .param("organizationId", organizationId).param("date", date).query(BigDecimal.class).single();
    }

    @Override
    public List<PaidInvoice> lastPaid(UUID organizationId, int perCustomer) {
        return jdbc.sql("""
                WITH paid AS (
                    SELECT i.id, i.customer_id, b.due_date, (
                        SELECT max(p.paid_on) FROM payment_allocations a
                        JOIN payments p ON p.organization_id = a.organization_id AND p.id = a.payment_id
                        WHERE a.organization_id = :organizationId AND a.invoice_id = i.id
                          AND NOT EXISTS (SELECT 1 FROM payment_reversals r
                              WHERE r.organization_id = :organizationId AND r.payment_id = p.id)) AS paid_on
                    FROM invoice_balances b
                    JOIN invoices i ON i.organization_id = b.organization_id AND i.id = b.invoice_id
                    WHERE b.organization_id = :organizationId AND b.outstanding = 0 AND b.received > 0
                ), numbered AS (
                    SELECT *, row_number() OVER (PARTITION BY customer_id ORDER BY paid_on DESC, id DESC) AS position
                    FROM paid
                )
                SELECT n.id, n.customer_id, c.name, n.due_date, n.paid_on
                FROM numbered n
                JOIN contacts c ON c.organization_id = :organizationId AND c.id = n.customer_id
                WHERE n.position <= :perCustomer
                ORDER BY n.customer_id, n.position""")
                .param("organizationId", organizationId).param("perCustomer", perCustomer)
                .query((row, n) -> new PaidInvoice(row.getObject("id", UUID.class),
                        row.getObject("customer_id", UUID.class), row.getString("name"),
                        row.getObject("due_date", LocalDate.class), row.getObject("paid_on", LocalDate.class)))
                .list();
    }
}
