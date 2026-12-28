package com.finguard.insights.internal;

import com.finguard.organization.OrganizationCreated;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Each business has one row, with its thresholds and the time of its last check. */
@Component
class AlertSettings {

    private final JdbcClient jdbc;

    AlertSettings(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Runs before the business is committed: they are saved together or not at all. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(OrganizationCreated event) {
        jdbc.sql("INSERT INTO alert_settings (organization_id) VALUES (:organizationId)")
                .param("organizationId", event.organizationId()).update();
    }

    /** Makes everything that changes the alerts of one business wait for each other until the transaction ends. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Thresholds lock(UUID organizationId) {
        return jdbc.sql("SELECT * FROM alert_settings WHERE organization_id = :organizationId FOR UPDATE")
                .param("organizationId", organizationId).query((row, n) -> thresholds(row)).single();
    }

    @Nullable Instant lastCheckedAt(UUID organizationId) {
        var moment = jdbc.sql("SELECT last_checked_at FROM alert_settings WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query((row, n) -> new LastCheck(row.getObject("last_checked_at", OffsetDateTime.class))).single().at();
        return moment == null ? null : moment.toInstant();
    }

    void setLastCheckedAt(UUID organizationId, Instant moment) {
        jdbc.sql("UPDATE alert_settings SET last_checked_at = :moment WHERE organization_id = :organizationId")
                .param("moment", moment.atOffset(ZoneOffset.UTC)).param("organizationId", organizationId).update();
    }

    private record LastCheck(@Nullable OffsetDateTime at) {
    }

    private static Thresholds thresholds(ResultSet row) throws SQLException {
        return new Thresholds(row.getBigDecimal("large_multiple"), row.getInt("large_min_history"),
                row.getBigDecimal("increase_percentage"), row.getBigDecimal("increase_min_amount"),
                row.getInt("delay_min_late"), row.getInt("delay_invoices"), row.getInt("delay_days"),
                row.getInt("duplicate_days"));
    }
}
