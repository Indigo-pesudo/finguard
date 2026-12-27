package com.finguard.reporting.internal;

import com.finguard.reporting.internal.ReportResponses.AgingAmounts;
import com.finguard.reporting.internal.ReportResponses.AgingReport;
import com.finguard.reporting.internal.ReportResponses.CategorySpending;
import com.finguard.reporting.internal.ReportResponses.CorrectionItem;
import com.finguard.reporting.internal.ReportResponses.CorrectionPage;
import com.finguard.reporting.internal.ReportResponses.CorrectionType;
import com.finguard.reporting.internal.ReportResponses.CustomerAging;
import com.finguard.reporting.internal.ReportResponses.SpendingReport;
import com.finguard.reporting.internal.ReportResponses.SummaryReport;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reads the tables of other modules with plain SQL, and never changes them. Each report is one statement, so all of
 * its figures come from the same moment. Every table in a statement is limited to the business.
 */
@Service
class ReportService {

    static final int PAGE_SIZE = 50;

    private final JdbcClient jdbc;
    private final Clock clock;

    ReportService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Both days are included. */
    record Period(LocalDate from, LocalDate to) {

        Period {
            BusinessDates.check("from", from);
            BusinessDates.check("to", to);
            if (to.isBefore(from)) {
                throw ApiException.invalidField("to", "The last day cannot be before the first day.");
            }
        }
    }

    SummaryReport summary(UUID organizationId, Period period) {
        var today = BusinessDates.today(clock);
        return jdbc.sql("""
                WITH money_in AS (
                    SELECT COALESCE(sum(p.amount), 0.00) AS amount FROM payments p
                    WHERE p.organization_id = :organizationId AND p.paid_on BETWEEN :from AND :to
                      AND NOT EXISTS (SELECT 1 FROM payment_reversals r
                          WHERE r.organization_id = :organizationId AND r.payment_id = p.id)
                ), money_out AS (
                    SELECT COALESCE(sum(amount), 0.00) AS amount FROM expense_payments
                    WHERE organization_id = :organizationId AND paid_on BETWEEN :from AND :to AND reversed_at IS NULL
                ), receivable AS (
                    SELECT COALESCE(sum(outstanding), 0.00) AS amount,
                        COALESCE(sum(outstanding) FILTER (WHERE due_date < :today), 0.00) AS overdue
                    FROM invoice_balances WHERE organization_id = :organizationId
                ), payable AS (
                    SELECT COALESCE(sum(e.amount), 0.00) AS amount,
                        COALESCE(sum(e.amount) FILTER (WHERE e.due_date < :today), 0.00) AS overdue
                    FROM expenses e
                    WHERE e.organization_id = :organizationId AND e.voided_at IS NULL
                      AND NOT EXISTS (SELECT 1 FROM expense_payments p WHERE p.organization_id = :organizationId
                          AND p.expense_id = e.id AND p.reversed_at IS NULL)
                )
                SELECT i.amount AS money_in, o.amount AS money_out, i.amount - o.amount AS difference,
                    r.amount AS receivable, r.overdue AS receivable_overdue,
                    p.amount AS payable, p.overdue AS payable_overdue
                FROM money_in i, money_out o, receivable r, payable p""")
                .param("organizationId", organizationId).param("from", period.from()).param("to", period.to())
                .param("today", today)
                .query((row, n) -> new SummaryReport(money(row, "money_in"), money(row, "money_out"),
                        money(row, "difference"), today, money(row, "receivable"), money(row, "receivable_overdue"),
                        money(row, "payable"), money(row, "payable_overdue")))
                .single();
    }

    /** The largest amount first. The row without a customer is the total. */
    AgingReport receivablesAging(UUID organizationId) {
        var today = BusinessDates.today(clock);
        var customers = new ArrayList<CustomerAging>();
        var total = new AgingAmounts[] {null};
        jdbc.sql("""
                WITH owed AS (
                    SELECT c.id, c.name, b.outstanding, CAST(:today AS date) - b.due_date AS days_late
                    FROM invoice_balances b
                    JOIN invoices i ON i.organization_id = b.organization_id AND i.id = b.invoice_id
                    JOIN contacts c ON c.organization_id = i.organization_id AND c.id = i.customer_id
                    WHERE b.organization_id = :organizationId AND b.outstanding > 0
                )
                SELECT id, name,
                    COALESCE(sum(outstanding) FILTER (WHERE days_late <= 0), 0.00) AS not_due,
                    COALESCE(sum(outstanding) FILTER (WHERE days_late BETWEEN 1 AND 30), 0.00) AS days_1_to_30,
                    COALESCE(sum(outstanding) FILTER (WHERE days_late BETWEEN 31 AND 60), 0.00) AS days_31_to_60,
                    COALESCE(sum(outstanding) FILTER (WHERE days_late BETWEEN 61 AND 90), 0.00) AS days_61_to_90,
                    COALESCE(sum(outstanding) FILTER (WHERE days_late > 90), 0.00) AS over_90,
                    COALESCE(sum(outstanding), 0.00) AS total
                FROM owed GROUP BY GROUPING SETS ((id, name), ())
                ORDER BY total DESC, lower(name), id""")
                .param("organizationId", organizationId).param("today", today)
                .query(row -> {
                    var amounts = new AgingAmounts(money(row, "not_due"), money(row, "days_1_to_30"),
                            money(row, "days_31_to_60"), money(row, "days_61_to_90"), money(row, "over_90"),
                            money(row, "total"));
                    var customerId = row.getObject("id", UUID.class);
                    if (customerId == null) {
                        total[0] = amounts;
                    } else {
                        customers.add(new CustomerAging(customerId, row.getString("name"), amounts));
                    }
                });
        return new AgingReport(today, customers, total[0]);
    }

    /** The largest amount first. */
    SpendingReport spending(UUID organizationId, Period period) {
        var categories = jdbc.sql("""
                SELECT c.id, c.name, sum(e.amount) AS amount
                FROM expenses e
                JOIN expense_categories c ON c.organization_id = e.organization_id AND c.id = e.category_id
                WHERE e.organization_id = :organizationId AND e.expense_date BETWEEN :from AND :to
                  AND e.voided_at IS NULL
                GROUP BY c.id, c.name ORDER BY sum(e.amount) DESC, lower(c.name)""")
                .param("organizationId", organizationId).param("from", period.from()).param("to", period.to())
                .query((row, n) -> new CategorySpending(row.getObject("id", UUID.class), row.getString("name"),
                        money(row, "amount")))
                .list();
        var total = categories.stream().map(c -> new BigDecimal(c.amount()))
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        return new SpendingReport(categories, total.toString());
    }

    /**
     * Payments that no longer count, by their original date, because that is the period whose totals changed.
     * The latest correction first.
     */
    CorrectionPage corrections(UUID organizationId, Period period, int page) {
        var found = jdbc.sql("""
                SELECT 'CUSTOMER_PAYMENT' AS type, p.id AS record_id, c.name, p.amount, p.paid_on,
                    r.reversed_at, r.reason, p.id AS payment_id
                FROM payment_reversals r
                JOIN payments p ON p.organization_id = r.organization_id AND p.id = r.payment_id
                JOIN contacts c ON c.organization_id = p.organization_id AND c.id = p.customer_id
                WHERE r.organization_id = :organizationId AND p.paid_on BETWEEN :from AND :to
                UNION ALL
                SELECT 'EXPENSE_PAYMENT', e.id, e.description, p.amount, p.paid_on, p.reversed_at, p.reversal_reason, p.id
                FROM expense_payments p
                JOIN expenses e ON e.organization_id = p.organization_id AND e.id = p.expense_id
                WHERE p.organization_id = :organizationId AND p.reversed_at IS NOT NULL
                  AND p.paid_on BETWEEN :from AND :to
                ORDER BY reversed_at DESC, payment_id DESC LIMIT :limit OFFSET :offset""")
                .param("organizationId", organizationId).param("from", period.from()).param("to", period.to())
                // One more than fits, to see whether there is another page.
                .param("limit", PAGE_SIZE + 1).param("offset", (long) page * PAGE_SIZE)
                .query((row, n) -> new CorrectionItem(CorrectionType.valueOf(row.getString("type")),
                        row.getObject("record_id", UUID.class), row.getString("name"), money(row, "amount"),
                        row.getObject("paid_on", LocalDate.class),
                        row.getObject("reversed_at", OffsetDateTime.class).toInstant(), row.getString("reason")))
                .list();
        return new CorrectionPage(found.stream().limit(PAGE_SIZE).toList(), found.size() > PAGE_SIZE);
    }

    private static String money(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column).toString();
    }
}
