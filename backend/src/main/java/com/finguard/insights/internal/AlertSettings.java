package com.finguard.insights.internal;

import com.finguard.organization.OrganizationCreated;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
    public Current lock(UUID organizationId) {
        return jdbc.sql("SELECT * FROM alert_settings WHERE organization_id = :organizationId FOR UPDATE")
                .param("organizationId", organizationId).query((row, n) -> current(row)).single();
    }

    Current get(UUID organizationId) {
        return jdbc.sql("SELECT * FROM alert_settings WHERE organization_id = :organizationId")
                .param("organizationId", organizationId).query((row, n) -> current(row)).single();
    }

    /** The row must be locked. */
    void update(UUID organizationId, Thresholds limits) {
        jdbc.sql("""
                        UPDATE alert_settings SET large_multiple = :largeMultiple, large_min_history = :largeMinHistory,
                            increase_percentage = :increasePercentage, increase_min_amount = :increaseMinAmount,
                            delay_min_late = :delayMinLate, delay_invoices = :delayInvoices, delay_days = :delayDays,
                            duplicate_days = :duplicateDays, version = version + 1
                        WHERE organization_id = :organizationId""")
                .param("largeMultiple", limits.largeMultiple()).param("largeMinHistory", limits.largeMinHistory())
                .param("increasePercentage", limits.increasePercentage())
                .param("increaseMinAmount", limits.increaseMinAmount())
                .param("delayMinLate", limits.delayMinLate()).param("delayInvoices", limits.delayInvoices())
                .param("delayDays", limits.delayDays()).param("duplicateDays", limits.duplicateDays())
                .param("organizationId", organizationId).update();
    }

    /** Businesses whose last check was before {@code moment}, or that were never checked. */
    List<UUID> notCheckedSince(Instant moment) {
        return jdbc.sql("""
                        SELECT organization_id FROM alert_settings
                        WHERE last_checked_at IS NULL OR last_checked_at < :moment
                        ORDER BY last_checked_at NULLS FIRST, organization_id""")
                .param("moment", moment.atOffset(ZoneOffset.UTC)).query(UUID.class).list();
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

    record Current(Thresholds limits, long version) {
    }

    private record LastCheck(@Nullable OffsetDateTime at) {
    }

    private static Current current(ResultSet row) throws SQLException {
        return new Current(new Thresholds(row.getBigDecimal("large_multiple"), row.getInt("large_min_history"),
                row.getBigDecimal("increase_percentage"), row.getBigDecimal("increase_min_amount"),
                row.getInt("delay_min_late"), row.getInt("delay_invoices"), row.getInt("delay_days"),
                row.getInt("duplicate_days")), row.getLong("version"));
    }
}
