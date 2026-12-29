package com.finguard.insights.internal;

import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/** The limits of one business. The table alert_settings explains each and holds the starting values. */
record Thresholds(BigDecimal largeMultiple, int largeMinHistory, BigDecimal increasePercentage,
        BigDecimal increaseMinAmount, int delayMinLate, int delayInvoices, int delayDays, int duplicateDays) {

    /** By field name, for the audit log. "2.00" and "2" are the same limit. */
    Map<String, Object> values() {
        var values = new LinkedHashMap<String, Object>();
        values.put("largeMultiple", Money.withoutTrailingZeros(largeMultiple));
        values.put("largeMinHistory", largeMinHistory);
        values.put("increasePercentage", Money.withoutTrailingZeros(increasePercentage));
        values.put("increaseMinAmount", Money.round(increaseMinAmount).toPlainString());
        values.put("delayMinLate", delayMinLate);
        values.put("delayInvoices", delayInvoices);
        values.put("delayDays", delayDays);
        values.put("duplicateDays", duplicateDays);
        return values;
    }
}
