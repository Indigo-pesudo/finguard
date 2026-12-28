package com.finguard.insights.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code otherRecordId} is the other expense of a possible duplicate. */
record AlertResponse(UUID id, AlertRule rule, AlertStatus status, String message, LocalDate happenedOn,
        AlertRecordType recordType, UUID recordId, @Nullable UUID otherRecordId, Instant raisedAt) {

    /** {@code lastCheckedAt} is null until the first check. */
    record AlertPage(List<AlertResponse> alerts, boolean hasMore, @Nullable Instant lastCheckedAt) {
    }

    record CheckResult(Instant checkedAt, int raised, int resolved) {
    }
}
