package com.finguard;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Work the application's own role is not allowed to do, such as emptying the audit log. */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static void clear(PostgreSQLContainer postgres) throws SQLException {
        execute(postgres, "TRUNCATE users, organizations, rate_limits, spring_session CASCADE");
    }

    public static void execute(PostgreSQLContainer postgres, String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(),
                        TestcontainersConfiguration.MIGRATOR, TestcontainersConfiguration.MIGRATOR_PASSWORD);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
