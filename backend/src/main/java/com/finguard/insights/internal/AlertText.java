package com.finguard.insights.internal;

import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Explains an alert in plain words. Every message contains the figures that caused it. */
final class AlertText {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private AlertText() {
    }

    static String of(AlertRule rule, Map<String, String> evidence) {
        return switch (rule) {
            case LARGE_EXPENSE -> "“%s” for %s is %s× your usual %s %s expense, based on %s earlier expenses."
                    .formatted(evidence.get("description"), rupees(evidence.get("amount")), times(evidence),
                            rupees(evidence.get("usual")), evidence.get("category"), evidence.get("basedOn"));
            case SPENDING_INCREASE -> "%s spending in %s was %s, which is %s%% above your usual %s a month, based on %s earlier months."
                    .formatted(evidence.get("category"), MONTH.format(YearMonth.parse(evidence.get("month"))),
                            rupees(evidence.get("amount")), percentageAbove(evidence), rupees(evidence.get("usual")),
                            evidence.get("basedOn"));
            case OVERDUE_INVOICE -> "Invoice %s to %s was due on %s, and %s is still owed."
                    .formatted(evidence.get("invoiceNumber"), evidence.get("customer"), date(evidence.get("dueDate")),
                            rupees(evidence.get("amount")));
            case REPEATED_DELAY -> "%s paid %s of their last %s paid invoices more than %s days late."
                    .formatted(evidence.get("customer"), evidence.get("late"), evidence.get("basedOn"),
                            evidence.get("days"));
            case POSSIBLE_DUPLICATE -> "“%s” on %s and “%s” on %s are both %s to %s. One of them may be a duplicate."
                    .formatted(evidence.get("otherDescription"), date(evidence.get("otherDate")),
                            evidence.get("description"), date(evidence.get("date")), rupees(evidence.get("amount")),
                            evidence.get("vendor"));
            case BUDGET_NEAR -> "%s spending in %s is %s, which is %s%% of its %s limit."
                    .formatted(evidence.get("category"), MONTH.format(YearMonth.parse(evidence.get("month"))),
                            rupees(evidence.get("amount")), evidence.get("percentage"), rupees(evidence.get("limit")));
            case BUDGET_OVER -> "%s spending in %s is %s, which is %s over its %s limit."
                    .formatted(evidence.get("category"), MONTH.format(YearMonth.parse(evidence.get("month"))),
                            rupees(evidence.get("amount")), rupees(new BigDecimal(evidence.get("amount"))
                                    .subtract(new BigDecimal(evidence.get("limit"))).toPlainString()),
                            rupees(evidence.get("limit")));
        };
    }

    /** With Indian grouping, and without paise if there are none: "1234567.00" becomes "₹12,34,567". */
    static String rupees(String amount) {
        var parts = Money.round(new BigDecimal(amount)).toPlainString().split("\\.");
        var grouped = parts[0].replaceAll("(?<=\\d)(?=(\\d\\d)*\\d{3}$)", ",");
        return "₹" + grouped + (parts[1].equals("00") ? "" : "." + parts[1]);
    }

    private static String times(Map<String, String> evidence) {
        return ratio(new BigDecimal(evidence.get("amount")), new BigDecimal(evidence.get("usual")));
    }

    private static String percentageAbove(Map<String, String> evidence) {
        var usual = new BigDecimal(evidence.get("usual"));
        return ratio(new BigDecimal(evidence.get("amount")).subtract(usual).movePointRight(2), usual);
    }

    private static String ratio(BigDecimal amount, BigDecimal usual) {
        return Money.withoutTrailingZeros(amount.divide(usual, 1, RoundingMode.HALF_UP));
    }

    private static String date(String date) {
        return DATE.format(LocalDate.parse(date));
    }
}
