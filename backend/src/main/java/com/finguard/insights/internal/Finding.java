package com.finguard.insights.internal;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Something a rule noticed. The same {@code fingerprint} always means the same alert.
 *
 * @param recent if false, it only keeps an existing alert open. It is too old to raise a new one.
 */
record Finding(AlertRule rule, String fingerprint, AlertRecordType recordType, UUID recordId, LocalDate happenedOn,
        boolean recent, Map<String, String> evidence) {
}
