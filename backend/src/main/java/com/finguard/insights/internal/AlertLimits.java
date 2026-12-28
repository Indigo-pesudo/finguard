package com.finguard.insights.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** The thresholds as an Owner types them. Text, so a wrong value gets a message beside its field. */
record AlertLimits(String largeMultiple, String largeMinHistory, String increasePercentage, String increaseMinAmount,
        String delayMinLate, String delayInvoices, String delayDays, String duplicateDays) {

    /** The same ranges as the constraints of the table alert_settings. */
    Thresholds check() {
        var multiple = decimal("largeMultiple", largeMultiple, "1.01", "100");
        var history = whole("largeMinHistory", largeMinHistory, 3, 100);
        var percentage = decimal("increasePercentage", increasePercentage, "0.01", "999.99");
        var minAmount = decimal("increaseMinAmount", increaseMinAmount, "0", Money.MAX.toPlainString());
        var invoices = whole("delayInvoices", delayInvoices, 1, 20);
        var late = whole("delayMinLate", delayMinLate, 1, 20);
        if (late > invoices) {
            throw ApiException.invalidField("delayMinLate", "This cannot be more than the invoices looked at.");
        }
        return new Thresholds(multiple, history, percentage, minAmount, late, invoices,
                whole("delayDays", delayDays, 0, 365), whole("duplicateDays", duplicateDays, 0, 31));
    }

    private static BigDecimal decimal(String field, @Nullable String text, String min, String max) {
        var value = text == null ? "" : text.strip();
        if (value.matches("[0-9]{1,12}(\\.[0-9]{1,2})?")) {
            var number = new BigDecimal(value);
            if (number.compareTo(new BigDecimal(min)) >= 0 && number.compareTo(new BigDecimal(max)) <= 0) {
                return number;
            }
        }
        throw ApiException.invalidField(field,
                "Enter a number from %s to %s, with at most two decimals.".formatted(min, max));
    }

    private static int whole(String field, @Nullable String text, int min, int max) {
        var value = text == null ? "" : text.strip();
        if (value.matches("[0-9]{1,3}")) {
            var number = Integer.parseInt(value);
            if (number >= min && number <= max) {
                return number;
            }
        }
        throw ApiException.invalidField(field, "Enter a whole number from %d to %d.".formatted(min, max));
    }
}
