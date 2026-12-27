package com.finguard;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import schemaprobe.EntityWithoutTable;

/** Proves Hibernate checks the schema: an entity without a migration must stop startup. */
class SchemaValidationTest {

    @Test
    void startupFailsWhenAnEntityHasNoTable() {
        var application = new SpringApplicationBuilder(
                FinGuardApplication.class, TestcontainersConfiguration.class, ScanProbeEntity.class)
                .web(WebApplicationType.NONE);

        assertThatThrownBy(() -> application.run().close())
                .hasStackTraceContaining("missing table [entity_without_table]");
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = EntityWithoutTable.class)
    static class ScanProbeEntity {
    }
}
