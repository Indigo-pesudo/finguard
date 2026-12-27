package com.finguard.audit;

import java.time.Instant;
import java.util.List;
import java.util.Map;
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
    }

    record Event(UUID id, Instant occurredAt, UUID actorId, String actorName, String action, String recordType,
            UUID recordId, Map<String, Change> changes) {
    }

    record Page(List<Event> events, boolean hasMore) {
    }
}
