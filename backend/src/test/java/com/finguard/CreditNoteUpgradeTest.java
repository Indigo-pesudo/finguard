package com.finguard;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** Upgrades a database of version 0.3.0 that already has invoices and payments. */
class CreditNoteUpgradeTest {

    @Test
    void existingBalancesStayTheSame() throws SQLException {
        try (var postgres = new TestcontainersConfiguration().postgres()) {
            postgres.start();
            var flyway = Flyway.configure().dataSource(postgres.getJdbcUrl(), TestcontainersConfiguration.MIGRATOR,
                    TestcontainersConfiguration.MIGRATOR_PASSWORD);
            flyway.target("11").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                    TestcontainersConfiguration.MIGRATOR, TestcontainersConfiguration.MIGRATOR_PASSWORD);
                    var statement = connection.createStatement()) {
                statement.execute(RECORDS);
                var before = balances(statement);
                assertThat(before).containsExactly("1000.00 0.00", "1000.00 0.00", "0.00 1000.00", "400.50 599.50",
                        "0.00 0.00");
                flyway.target("latest").load().migrate();
                assertThat(balances(statement)).isEqualTo(before);
                try (var row = statement.executeQuery("SELECT sum(credited) FROM invoice_balances")) {
                    row.next();
                    assertThat(row.getString(1)).isEqualTo("0.00");
                }
            }
        }
    }

    private static List<String> balances(Statement statement) throws SQLException {
        var found = new ArrayList<String>();
        try (var row = statement.executeQuery("""
                SELECT received, outstanding FROM invoice_balances b JOIN invoices i ON i.id = b.invoice_id
                ORDER BY sequence_number""")) {
            while (row.next()) {
                found.add(row.getString(1) + " " + row.getString(2));
            }
        }
        return found;
    }

    /** Invoices 1 to 6: paid, paid in two parts, payment reversed, partly paid, for ₹0, and void. */
    private static final String RECORDS = """
            CREATE FUNCTION pg_temp.id(kind int, n int) RETURNS uuid LANGUAGE sql
                RETURN lpad((kind * 1000 + n)::text, 32, '0')::uuid;
            INSERT INTO users (id, email, display_name, password_hash, created_at)
                VALUES (pg_temp.id(1, 1), 'asha@example.com', 'Asha', 'x', now());
            INSERT INTO organizations (id, legal_name, address, state_code, gst_status, invoice_prefix,
                    round_off_enabled, version, created_at)
                VALUES (pg_temp.id(2, 1), 'Shop', 'Pune', '27', 'UNREGISTERED', 'INV', false, 0, now());
            INSERT INTO contacts (id, organization_id, name, customer, vendor, state_code, version, created_at)
                VALUES (pg_temp.id(3, 1), pg_temp.id(2, 1), 'Ravi', true, false, '27', 0, now());
            INSERT INTO invoices (id, organization_id, customer_id, status, invoice_date, due_date, place_of_supply,
                    gross_total, discount_total, taxable_total, tax_total, round_off_amount, total, version, created_at,
                    updated_at, document_type, financial_year, sequence_number, invoice_number, issued_at,
                    round_off_enabled, seller_legal_name, seller_address, seller_state_code, seller_gst_status,
                    customer_name, customer_state_code, voided_at, void_reason)
                SELECT pg_temp.id(4, n), pg_temp.id(2, 1), pg_temp.id(3, 1), CASE n WHEN 6 THEN 'VOID' ELSE 'ISSUED' END,
                    '2026-12-01', '2026-12-31', '27', t, 0, t, 0, 0, t, 1, now(), now(), 'INVOICE', 2026, n,
                    'INV/26-27/000' || n, now(), false, 'Shop', 'Pune', '27', 'UNREGISTERED', 'Ravi', '27',
                    CASE n WHEN 6 THEN now() END, CASE n WHEN 6 THEN 'Mistake' END
                FROM generate_series(1, 6) n, LATERAL (SELECT CASE n WHEN 5 THEN 0 ELSE 1000 END AS t) x;
            INSERT INTO payments (id, organization_id, customer_id, paid_on, amount, method, idempotency_key,
                    request_hash, recorded_by, recorded_at)
                SELECT pg_temp.id(5, n), pg_temp.id(2, 1), pg_temp.id(3, 1), '2026-12-05', a, 'UPI', pg_temp.id(6, n),
                    repeat('0', 64), pg_temp.id(1, 1), now()
                FROM (VALUES (1, 1000), (2, 300), (3, 700), (4, 1000), (5, 400.50)) p (n, a);
            INSERT INTO payment_allocations (organization_id, customer_id, payment_id, invoice_id, amount)
                SELECT pg_temp.id(2, 1), pg_temp.id(3, 1), pg_temp.id(5, p), pg_temp.id(4, i), a
                FROM (VALUES (1, 1, 1000), (2, 2, 300), (3, 2, 700), (4, 3, 1000), (5, 4, 400.50)) x (p, i, a);
            INSERT INTO payment_reversals (payment_id, organization_id, reason, reversed_by, reversed_at)
                VALUES (pg_temp.id(5, 4), pg_temp.id(2, 1), 'Bounced', pg_temp.id(1, 1), now());
            """;
}
