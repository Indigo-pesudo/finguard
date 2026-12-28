package com.finguard.insights.internal;

/** RESOLVED means that the last check no longer found the cause, for example because the invoice was paid. */
enum AlertStatus {
    OPEN, DISMISSED, RESOLVED
}
