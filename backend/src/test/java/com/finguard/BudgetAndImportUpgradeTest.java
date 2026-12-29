package com.finguard;

import static com.finguard.CreditNoteUpgradeTest.balances;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** Upgrades a database from before budgets and imports that already has invoices, expenses and an alert. */
class BudgetAndImportUpgradeTest {

    @Test
    void existingRecordsStayTheSame() throws SQLException {
        try (var postgres = new TestcontainersConfiguration().postgres()) {
            postgres.start();
            var flyway = Flyway.configure().dataSource(postgres.getJdbcUrl(), TestcontainersConfiguration.MIGRATOR,
                    TestcontainersConfiguration.MIGRATOR_PASSWORD);
            flyway.target("13").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                    TestcontainersConfiguration.MIGRATOR, TestcontainersConfiguration.MIGRATOR_PASSWORD);
                    var statement = connection.createStatement()) {
                statement.execute(CreditNoteUpgradeTest.RECORDS);
                statement.execute(EXPENSES);
                var balances = balances(statement);
                var records = records(statement);
                assertThat(records).hasSize(4);
                flyway.target("latest").load().migrate();
                assertThat(balances(statement)).isEqualTo(balances);
                assertThat(records(statement)).isEqualTo(records);
            }
        }
    }

    private static List<String> records(Statement statement) throws SQLException {
        var found = new ArrayList<String>();
        try (var row = statement.executeQuery("""
                SELECT to_jsonb(c)::text FROM contacts c UNION ALL SELECT to_jsonb(e)::text FROM expenses e
                UNION ALL SELECT to_jsonb(a)::text FROM anomaly_alerts a ORDER BY 1""")) {
            while (row.next()) {
                found.add(row.getString(1));
            }
        }
        return found;
    }

    private static final String EXPENSES = """
            INSERT INTO expense_categories (id, organization_id, name, created_at)
                VALUES (pg_temp.id(20, 1), pg_temp.id(2, 1), 'Rent', now());
            INSERT INTO expenses (id, organization_id, category_id, description, amount, expense_date, due_date,
                    voided_at, voided_by, void_reason, idempotency_key, request_hash, version, created_by, created_at,
                    updated_at)
                VALUES (pg_temp.id(21, 1), pg_temp.id(2, 1), pg_temp.id(20, 1), 'December', 1200.50, '2026-12-01',
                    '2026-12-05', NULL, NULL, NULL, pg_temp.id(22, 1), repeat('0', 64), 0, pg_temp.id(1, 1), now(), now()),
                (pg_temp.id(21, 2), pg_temp.id(2, 1), pg_temp.id(20, 1), 'Typo', 99, '2026-12-01', '2026-12-01', now(),
                    pg_temp.id(1, 1), 'Typo', pg_temp.id(22, 2), repeat('0', 64), 1, pg_temp.id(1, 1), now(), now());
            INSERT INTO anomaly_alerts (id, organization_id, rule, fingerprint, record_type, record_id, happened_on,
                    evidence, status, raised_at)
                VALUES (pg_temp.id(23, 1), pg_temp.id(2, 1), 'LARGE_EXPENSE', 'LARGE_EXPENSE:1', 'EXPENSE',
                    pg_temp.id(21, 1), '2026-12-01', '{"amount": "1200.50"}', 'OPEN', now());
            """;
}
