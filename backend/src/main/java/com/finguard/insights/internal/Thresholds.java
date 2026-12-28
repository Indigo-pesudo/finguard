package com.finguard.insights.internal;

import java.math.BigDecimal;

/** The limits of one business. The table alert_settings explains each and holds the starting values. */
record Thresholds(BigDecimal largeMultiple, int largeMinHistory, BigDecimal increasePercentage,
        BigDecimal increaseMinAmount, int delayMinLate, int delayInvoices, int delayDays, int duplicateDays) {
}
