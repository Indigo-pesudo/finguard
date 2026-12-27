package com.finguard.audit.internal;

import com.finguard.audit.AuditLog;
import com.finguard.identity.UserDirectory;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
class JdbcAuditLog implements AuditLog {

    private static final TypeReference<Map<String, Change>> CHANGES = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final UserDirectory users;
    private final Clock clock;

    JdbcAuditLog(JdbcClient jdbc, JsonMapper json, UserDirectory users, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID organizationId, UUID actorId, String action, String recordType, UUID recordId,
            Map<String, Change> changes) {
        jdbc.sql("""
                        INSERT INTO audit_events (id, organization_id, occurred_at, actor_id, actor_name,
                            action, record_type, record_id, changes)
                        VALUES (:id, :organizationId, :occurredAt, :actorId, :actorName,
                            :action, :recordType, :recordId, CAST(:changes AS jsonb))""")
                .param("id", UuidVersion7Strategy.INSTANCE.generateUuid(null))
                .param("organizationId", organizationId)
                .param("occurredAt", OffsetDateTime.now(clock))
                .param("actorId", actorId)
                .param("actorName", users.get(actorId).displayName())
                .param("action", action)
                .param("recordType", recordType)
                .param("recordId", recordId)
                .param("changes", json.writeValueAsString(changes))
                .update();
    }

    @Override
    @Transactional(readOnly = true)
    public Page list(UUID organizationId, int page, int size) {
        // One extra row tells us whether there is another page.
        List<Event> events = jdbc.sql("""
                        SELECT * FROM audit_events WHERE organization_id = :organizationId
                        ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset""")
                .param("organizationId", organizationId)
                .param("limit", size + 1)
                .param("offset", (long) page * size)
                .query((row, n) -> new Event(
                        row.getObject("id", UUID.class),
                        row.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                        row.getObject("actor_id", UUID.class),
                        row.getString("actor_name"),
                        row.getString("action"),
                        row.getString("record_type"),
                        row.getObject("record_id", UUID.class),
                        json.readValue(row.getString("changes"), CHANGES)))
                .list();
        return new Page(events.stream().limit(size).toList(), events.size() > size);
    }
}
