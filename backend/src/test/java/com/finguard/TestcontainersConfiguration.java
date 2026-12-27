package com.finguard;

import java.nio.file.Path;
import org.springframework.boot.flyway.autoconfigure.FlywayConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Starts a temporary PostgreSQL for tests, using the same role setup script as development.
 * As in the real application, Flyway and the application connect with different roles.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    static final String MIGRATOR = "finguard_migrator";
    static final String MIGRATOR_PASSWORD = "test-migrator";
    private static final String APP = "finguard_app";
    private static final String APP_PASSWORD = "test-app";

    @Bean
    PostgreSQLContainer postgres() {
        // Keep the version in step with compose.yaml. See docs/adr/0001-technology-versions.md.
        return new PostgreSQLContainer("postgres:18.7")
                .withEnv("MIGRATION_DB_PASSWORD", MIGRATOR_PASSWORD)
                .withEnv("APP_DB_PASSWORD", APP_PASSWORD)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(Path.of("..", "docker", "postgres", "init", "01-create-roles.sh")),
                        "/docker-entrypoint-initdb.d/01-create-roles.sh");
    }

    @Bean
    JdbcConnectionDetails applicationConnection(PostgreSQLContainer postgres) {
        return new JdbcConnectionDetails() {
            @Override
            public String getUsername() {
                return APP;
            }

            @Override
            public String getPassword() {
                return APP_PASSWORD;
            }

            @Override
            public String getJdbcUrl() {
                return postgres.getJdbcUrl();
            }
        };
    }

    @Bean
    FlywayConnectionDetails migrationConnection(PostgreSQLContainer postgres) {
        return new FlywayConnectionDetails() {
            @Override
            public String getUsername() {
                return MIGRATOR;
            }

            @Override
            public String getPassword() {
                return MIGRATOR_PASSWORD;
            }

            @Override
            public String getJdbcUrl() {
                return postgres.getJdbcUrl();
            }
        };
    }
}
