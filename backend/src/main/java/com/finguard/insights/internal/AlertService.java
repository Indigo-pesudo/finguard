package com.finguard.insights.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.expenses.Budgets;
import com.finguard.expenses.ExpenseHistory;
import com.finguard.insights.internal.AlertResponse.AlertPage;
import com.finguard.insights.internal.AlertResponse.CheckResult;
import com.finguard.insights.internal.AlertResponse.LimitsResponse;
import com.finguard.invoicing.InvoiceHistory;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Runs the rules and keeps one alert for each thing they find. Every change locks the settings row first. */
@Service
class AlertService {

    static final int PAGE_SIZE = 50;
    private static final TypeReference<Map<String, String>> EVIDENCE = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final AlertSettings settings;
    private final InvoiceHistory invoices;
    private final ExpenseHistory expenses;
    private final Budgets budgets;
    private final AuditLog audit;
    private final Clock clock;

    AlertService(JdbcClient jdbc, JsonMapper json, AlertSettings settings, InvoiceHistory invoices,
            ExpenseHistory expenses, Budgets budgets, AuditLog audit, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.settings = settings;
        this.invoices = invoices;
        this.expenses = expenses;
        this.budgets = budgets;
        this.audit = audit;
        this.clock = clock;
    }

    private record Saved(UUID id, String fingerprint, AlertStatus status) {
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public AlertPage list(UUID organizationId, AlertStatus status, int page) {
        // One extra row tells us whether there is another page.
        var alerts = jdbc.sql("""
                        SELECT * FROM anomaly_alerts WHERE organization_id = :organizationId AND status = :status
                        ORDER BY raised_at DESC, id DESC LIMIT :limit OFFSET :offset""")
                .param("organizationId", organizationId).param("status", status.name())
                .param("limit", PAGE_SIZE + 1).param("offset", (long) page * PAGE_SIZE)
                .query((row, n) -> response(row)).list();
        return new AlertPage(alerts.stream().limit(PAGE_SIZE).toList(), alerts.size() > PAGE_SIZE,
                countOpen(organizationId), settings.lastCheckedAt(organizationId));
    }

    /**
     * Raises alerts for what is new, updates the open ones, and resolves those whose cause is gone. A dismissed alert
     * stays dismissed. A resolved alert opens again if its cause returns, for example when a payment is reversed.
     */
    @Transactional
    public CheckResult check(UUID organizationId) {
        var limits = settings.lock(organizationId).limits();
        var now = clock.instant();
        var saved = jdbc.sql("""
                        SELECT id, fingerprint, status FROM anomaly_alerts WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((row, n) -> new Saved(row.getObject("id", UUID.class), row.getString("fingerprint"),
                        AlertStatus.valueOf(row.getString("status")))).list().stream()
                .collect(Collectors.toMap(Saved::fingerprint, Function.identity()));

        int raised = 0;
        for (var finding : findings(organizationId, limits, BusinessDates.today(clock))) {
            var known = saved.remove(finding.fingerprint());
            if (known == null) {
                if (finding.recent()) {
                    insert(organizationId, finding, now);
                    raised++;
                }
            } else if (known.status() == AlertStatus.OPEN) {
                update(organizationId, known.id(), finding);
            } else if (known.status() == AlertStatus.RESOLVED && finding.recent()) {
                reopen(organizationId, known.id(), now);
                update(organizationId, known.id(), finding);
                raised++;
            }
        }
        int resolved = 0;
        for (var gone : saved.values()) {
            if (gone.status() == AlertStatus.OPEN) {
                resolve(organizationId, gone.id(), now);
                resolved++;
            }
        }
        settings.setLastCheckedAt(organizationId, now);
        return new CheckResult(now, raised, resolved);
    }

    @Transactional
    public AlertResponse dismiss(UUID organizationId, UUID userId, UUID alertId) {
        settings.lock(organizationId);
        var alert = get(organizationId, alertId);
        if (alert.status() != AlertStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "ALERT_NOT_OPEN",
                    "This alert is no longer open. Reload the page to see its status.");
        }
        jdbc.sql("""
                        UPDATE anomaly_alerts SET status = 'DISMISSED', dismissed_at = :now, dismissed_by = :userId
                        WHERE organization_id = :organizationId AND id = :id""")
                .param("now", clock.instant().atOffset(ZoneOffset.UTC)).param("userId", userId)
                .param("organizationId", organizationId).param("id", alertId).update();
        audit.record(organizationId, userId, "ALERT_DISMISSED", "ALERT", alertId,
                Map.of("alert", new Change(null, alert.message())));
        return get(organizationId, alertId);
    }

    @Transactional(readOnly = true)
    public LimitsResponse limits(UUID organizationId) {
        return response(settings.get(organizationId));
    }

    /**
     * Checks again at once, so the open alerts always match the limits. {@code expectedVersion} is the version the
     * user was looking at, so no one's change is lost unseen.
     */
    @Transactional
    public LimitsResponse updateLimits(UUID organizationId, UUID userId, long expectedVersion, AlertLimits request) {
        var limits = request.check();
        var current = settings.lock(organizationId);
        if (current.version() != expectedVersion) {
            throw ApiException.changedBySomeoneElse();
        }
        var changes = Change.between(current.limits().values(), limits.values());
        if (!changes.isEmpty()) {
            settings.update(organizationId, limits);
            audit.record(organizationId, userId, "ALERT_LIMITS_UPDATED", "ALERT_SETTINGS", organizationId, changes);
            check(organizationId);
        }
        return response(settings.get(organizationId));
    }

    private int countOpen(UUID organizationId) {
        return jdbc.sql("""
                        SELECT count(*) FROM anomaly_alerts
                        WHERE organization_id = :organizationId AND status = 'OPEN'""")
                .param("organizationId", organizationId).query(Integer.class).single();
    }

    private static LimitsResponse response(AlertSettings.Current current) {
        var text = current.limits().values();
        return new LimitsResponse(new AlertLimits(text.get("largeMultiple").toString(),
                text.get("largeMinHistory").toString(), text.get("increasePercentage").toString(),
                text.get("increaseMinAmount").toString(), text.get("delayMinLate").toString(),
                text.get("delayInvoices").toString(), text.get("delayDays").toString(),
                text.get("duplicateDays").toString()), current.version());
    }

    private List<Finding> findings(UUID organizationId, Thresholds limits, LocalDate today) {
        var from = checkExpensesFrom(organizationId, today);
        var history = expenses.since(organizationId,
                from.withDayOfMonth(1).minusMonths(AnomalyRules.HISTORY_MONTHS));
        var findings = new ArrayList<Finding>();
        findings.addAll(AnomalyRules.largeExpenses(history, limits, from, today));
        findings.addAll(AnomalyRules.spendingIncreases(history, limits, from, today));
        findings.addAll(AnomalyRules.possibleDuplicates(history, limits, from, today));
        findings.addAll(AnomalyRules.overdueInvoices(invoices.overdue(organizationId, today)));
        findings.addAll(AnomalyRules.repeatedDelays(
                invoices.lastPaid(organizationId, limits.delayInvoices()), limits));
        findings.addAll(AnomalyRules.budgets(
                budgets.use(organizationId, checkBudgetsFrom(organizationId, today), YearMonth.from(today)), today));
        return findings;
    }

    /** Back to the oldest open budget alert, for the same reason as below. */
    private YearMonth checkBudgetsFrom(UUID organizationId, LocalDate today) {
        return YearMonth.from(jdbc.sql("""
                        SELECT LEAST(min(happened_on), :recent) FROM anomaly_alerts
                        WHERE organization_id = :organizationId AND status = 'OPEN'
                          AND rule IN ('BUDGET_NEAR', 'BUDGET_OVER')""")
                .param("recent", today.minusMonths(1)).param("organizationId", organizationId)
                .query(LocalDate.class).single());
    }

    /** Goes back to the oldest open alert, so an alert is resolved because its cause is gone and not by its age. */
    private LocalDate checkExpensesFrom(UUID organizationId, LocalDate today) {
        var recent = today.minusDays(AnomalyRules.RECENT_DAYS);
        return jdbc.sql("""
                        SELECT LEAST(min(happened_on), :recent) FROM anomaly_alerts
                        WHERE organization_id = :organizationId AND status = 'OPEN'
                          AND rule IN ('LARGE_EXPENSE', 'SPENDING_INCREASE', 'POSSIBLE_DUPLICATE')""")
                .param("recent", recent).param("organizationId", organizationId)
                .query(LocalDate.class).single();
    }

    private AlertResponse get(UUID organizationId, UUID alertId) {
        return jdbc.sql("SELECT * FROM anomaly_alerts WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId).param("id", alertId)
                .query((row, n) -> response(row)).optional().orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This alert does not exist."));
    }

    private void insert(UUID organizationId, Finding finding, Instant now) {
        jdbc.sql("""
                        INSERT INTO anomaly_alerts (id, organization_id, rule, fingerprint, record_type, record_id,
                            happened_on, evidence, status, raised_at)
                        VALUES (:id, :organizationId, :rule, :fingerprint, :recordType, :recordId,
                            :happenedOn, CAST(:evidence AS jsonb), 'OPEN', :now)""")
                .param("id", UuidVersion7Strategy.INSTANCE.generateUuid(null))
                .param("organizationId", organizationId).param("rule", finding.rule().name())
                .param("fingerprint", finding.fingerprint()).param("recordType", finding.recordType().name())
                .param("recordId", finding.recordId()).param("happenedOn", finding.happenedOn())
                .param("evidence", json.writeValueAsString(finding.evidence()))
                .param("now", now.atOffset(ZoneOffset.UTC)).update();
    }

    /** For example, a part payment lowers what is still owed. */
    private void update(UUID organizationId, UUID alertId, Finding finding) {
        jdbc.sql("""
                        UPDATE anomaly_alerts SET record_id = :recordId, happened_on = :happenedOn,
                            evidence = CAST(:evidence AS jsonb)
                        WHERE organization_id = :organizationId AND id = :id""")
                .param("recordId", finding.recordId()).param("happenedOn", finding.happenedOn())
                .param("evidence", json.writeValueAsString(finding.evidence()))
                .param("organizationId", organizationId).param("id", alertId).update();
    }

    private void reopen(UUID organizationId, UUID alertId, Instant now) {
        jdbc.sql("""
                        UPDATE anomaly_alerts SET status = 'OPEN', raised_at = :now, resolved_at = NULL
                        WHERE organization_id = :organizationId AND id = :id""")
                .param("now", now.atOffset(ZoneOffset.UTC)).param("organizationId", organizationId)
                .param("id", alertId).update();
    }

    private void resolve(UUID organizationId, UUID alertId, Instant now) {
        jdbc.sql("""
                        UPDATE anomaly_alerts SET status = 'RESOLVED', resolved_at = :now
                        WHERE organization_id = :organizationId AND id = :id""")
                .param("now", now.atOffset(ZoneOffset.UTC)).param("organizationId", organizationId)
                .param("id", alertId).update();
    }

    private AlertResponse response(ResultSet row) throws SQLException {
        var rule = AlertRule.valueOf(row.getString("rule"));
        var evidence = json.readValue(row.getString("evidence"), EVIDENCE);
        var otherId = evidence.get("otherId");
        return new AlertResponse(row.getObject("id", UUID.class), rule,
                AlertStatus.valueOf(row.getString("status")), AlertText.of(rule, evidence),
                row.getObject("happened_on", LocalDate.class),
                AlertRecordType.valueOf(row.getString("record_type")), row.getObject("record_id", UUID.class),
                otherId == null ? null : UUID.fromString(otherId),
                row.getObject("raised_at", OffsetDateTime.class).toInstant());
    }
}
