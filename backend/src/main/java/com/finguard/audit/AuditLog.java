package com.finguard.audit;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Append-only history of a business. The database refuses to change or delete events. */
public interface AuditLog {

    /**
     * Adds an event to the caller's transaction, so a change and its history are saved together or
     * not at all. Fails if there is no transaction.
     */
    void record(UUID organizationId, UUID actorId, String action, String recordType, UUID recordId,
            Map<String, Change> changes);

    /** Newest first. Page numbers start at 0. */
    Page list(UUID organizationId, int page, int size);

    /** One field's old and new value. Use null for "did not exist". */
    record Change(Object before, Object after) {

        /** Only the fields that differ. For a new record, {@code before} is an empty map. */
        public static Map<String, Change> between(Map<String, Object> before, Map<String, Object> after) {
            var changes = new LinkedHashMap<String, Change>();
            after.forEach((field, value) -> {
                if (!Objects.equals(before.get(field), value)) {
                    changes.put(field, new Change(before.get(field), value));
                }
            });
            return changes;
        }
    }

    record Event(UUID id, Instant occurredAt, UUID actorId, String actorName, String action, String recordType,
            UUID recordId, Map<String, Change> changes) {
    }

    record Page(List<Event> events, boolean hasMore) {
    }
}
