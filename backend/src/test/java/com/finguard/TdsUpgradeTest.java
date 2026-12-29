package com.finguard;

import static com.finguard.CreditNoteUpgradeTest.balances;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** Upgrades a database of version 0.4.0 that already has invoices, payments and credit notes. */
class TdsUpgradeTest {

    @Test
    void existingBalancesStayTheSame() throws SQLException {
        try (var postgres = new TestcontainersConfiguration().postgres()) {
            postgres.start();
            var flyway = Flyway.configure().dataSource(postgres.getJdbcUrl(), TestcontainersConfiguration.MIGRATOR,
                    TestcontainersConfiguration.MIGRATOR_PASSWORD);
            flyway.target("12").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                    TestcontainersConfiguration.MIGRATOR, TestcontainersConfiguration.MIGRATOR_PASSWORD);
                    var statement = connection.createStatement()) {
                // The lines come before issuing, because an issued invoice never changes.
                statement.execute(CreditNoteUpgradeTest.RECORDS);
                connection.setAutoCommit(false);
                statement.execute(CREDIT_NOTES);
                connection.commit();
                connection.setAutoCommit(true);
                var before = balances(statement);
                // Invoice 7 has an active credit of 250 and a void one of 100.
                assertThat(before).containsExactly("1000.00 0.00", "1000.00 0.00", "0.00 1000.00", "400.50 599.50",
                        "0.00 0.00", "0.00 750.00");
                flyway.target("latest").load().migrate();
                assertThat(balances(statement)).isEqualTo(before);
                try (var row = statement.executeQuery("SELECT sum(credited), sum(deducted) FROM invoice_balances")) {
                    row.next();
                    assertThat(row.getString(1)).isEqualTo("250.00");
                    assertThat(row.getString(2)).isEqualTo("0.00");
                }
            }
        }
    }

    private static final String CREDIT_NOTES = """
            INSERT INTO invoices (id, organization_id, customer_id, status, invoice_date, due_date, place_of_supply,
                    gross_total, discount_total, taxable_total, tax_total, round_off_amount, total, version, created_at,
                    updated_at)
                VALUES (pg_temp.id(4, 7), pg_temp.id(2, 1), pg_temp.id(3, 1), 'DRAFT', '2026-12-01', '2026-12-31', '27',
                    1000, 0, 1000, 0, 0, 1000, 0, now(), now());
            INSERT INTO invoice_lines (id, organization_id, invoice_id, position, description, quantity, unit_price,
                    gross, discount_amount, taxable_amount, tax_amount, total)
                VALUES (pg_temp.id(7, 1), pg_temp.id(2, 1), pg_temp.id(4, 7), 1, 'Paper', 1, 1000, 1000, 0, 1000, 0, 1000);
            UPDATE invoices i SET status = 'ISSUED', version = 1, document_type = s.document_type,
                    financial_year = s.financial_year, sequence_number = 7, invoice_number = 'INV/26-27/0007',
                    issued_at = s.issued_at, round_off_enabled = false, seller_legal_name = s.seller_legal_name,
                    seller_address = s.seller_address, seller_state_code = s.seller_state_code,
                    seller_gst_status = s.seller_gst_status, customer_name = s.customer_name,
                    customer_state_code = s.customer_state_code
                FROM invoices s WHERE i.id = pg_temp.id(4, 7) AND s.id = pg_temp.id(4, 1);
            INSERT INTO credit_notes (id, organization_id, customer_id, invoice_id, credit_date, financial_year,
                    sequence_number, credit_note_number, reason, invoice_number, invoice_date, seller_legal_name,
                    seller_address, seller_state_code, seller_gst_status, customer_name, customer_state_code,
                    taxable_total, tax_total, round_off_amount, total, idempotency_key, request_hash, issued_by,
                    issued_at, voided_at, voided_by, void_reason)
                SELECT pg_temp.id(8, n), pg_temp.id(2, 1), pg_temp.id(3, 1), pg_temp.id(4, 7), '2026-12-05', 2026, n,
                    'CN/26-27/000' || n, 'Returned', 'INV/26-27/0007', '2026-12-01', 'Shop', 'Pune', '27',
                    'UNREGISTERED', 'Ravi', '27', a, 0, 0, a, pg_temp.id(9, n), repeat('0', 64), pg_temp.id(1, 1), now(),
                    CASE n WHEN 2 THEN now() END, CASE n WHEN 2 THEN pg_temp.id(1, 1) END, CASE n WHEN 2 THEN 'Typo' END
                FROM (VALUES (1, 250), (2, 100)) c (n, a);
            INSERT INTO credit_note_lines (id, organization_id, invoice_id, credit_note_id, invoice_line_id, position,
                    description, taxable_amount, tax_amount, total)
                SELECT pg_temp.id(10, sequence_number), organization_id, invoice_id, id, pg_temp.id(7, 1), 1, 'Paper',
                    total, 0, total FROM credit_notes;
            INSERT INTO settlement_adjustments
                SELECT pg_temp.id(11, sequence_number), organization_id, customer_id, invoice_id, 'CREDIT_NOTE', id, total
                FROM credit_notes;
            """;
}
