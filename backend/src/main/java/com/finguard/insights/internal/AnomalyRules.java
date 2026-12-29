package com.finguard.insights.internal;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;

import com.finguard.expenses.BudgetUse;
import com.finguard.expenses.BudgetUse.Level;
import com.finguard.expenses.ExpenseHistory.PastExpense;
import com.finguard.invoicing.InvoiceHistory.OverdueInvoice;
import com.finguard.invoicing.InvoiceHistory.PaidInvoice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The rules from section 11 of docs/architecture.md, without a database or a clock.
 *
 * <p>Expenses must be oldest first and start {@link #HISTORY_MONTHS} months before the month of {@code from}. Only
 * those dated on or after {@code from} are checked. The older ones show what is usual.
 */
final class AnomalyRules {

    static final int HISTORY_MONTHS = 12;
    /** Older expenses raise no new alerts, so the first check does not list years of history. */
    static final int RECENT_DAYS = 90;

    private static final int MIN_MONTHS = 3;
    private static final int MAX_MONTHS = 6;
    /** 1.4826 makes the median absolute deviation comparable to a standard deviation. Three of those are unusual. */
    private static final BigDecimal SPREAD_LIMIT = new BigDecimal("1.4826").multiply(BigDecimal.valueOf(3));
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private AnomalyRules() {
    }

    static List<Finding> largeExpenses(List<PastExpense> expenses, Thresholds limits, LocalDate from,
            LocalDate today) {
        var findings = new ArrayList<Finding>();
        for (var category : byCategory(expenses)) {
            for (int i = 0; i < category.size(); i++) {
                var expense = category.get(i);
                if (expense.date().isBefore(from)) {
                    continue;
                }
                var firstDay = expense.date().minusMonths(HISTORY_MONTHS);
                var earlier = category.subList(0, i).stream().filter(e -> !e.date().isBefore(firstDay))
                        .map(PastExpense::amount).toList();
                if (earlier.size() < limits.largeMinHistory()) {
                    continue;
                }
                var usual = median(earlier);
                var spread = median(earlier.stream().map(a -> a.subtract(usual).abs()).toList());
                var aboveUsual = expense.amount().subtract(usual);
                if (expense.amount().compareTo(usual.multiply(limits.largeMultiple())) > 0
                        && aboveUsual.compareTo(spread.multiply(SPREAD_LIMIT)) > 0) {
                    // With the amount and category, so an alert that was dismissed returns if they change.
                    findings.add(new Finding(AlertRule.LARGE_EXPENSE,
                            fingerprint(AlertRule.LARGE_EXPENSE, expense.id(), expense.categoryId(), expense.amount()),
                            AlertRecordType.EXPENSE, expense.id(), expense.date(), isRecent(expense.date(), today),
                            Map.of("description", expense.description(), "category", expense.categoryName(),
                                    "amount", expense.amount().toPlainString(), "usual", usual.toPlainString(),
                                    "basedOn", String.valueOf(earlier.size()))));
                }
            }
        }
        return findings;
    }

    /** Only complete months count. A month without expenses counts as zero, once the category has been used. */
    static List<Finding> spendingIncreases(List<PastExpense> expenses, Thresholds limits, LocalDate from,
            LocalDate today) {
        var findings = new ArrayList<Finding>();
        var lastComplete = YearMonth.from(today).minusMonths(1);
        for (var category : byCategory(expenses)) {
            var totals = new LinkedHashMap<YearMonth, BigDecimal>();
            category.forEach(e -> totals.merge(YearMonth.from(e.date()), e.amount(), BigDecimal::add));
            var firstMonth = YearMonth.from(category.getFirst().date());
            for (var month = YearMonth.from(from); !month.isAfter(lastComplete); month = month.plusMonths(1)) {
                var earlier = new ArrayList<BigDecimal>();
                for (int back = 1; back <= MAX_MONTHS && !month.minusMonths(back).isBefore(firstMonth); back++) {
                    earlier.add(totals.getOrDefault(month.minusMonths(back), BigDecimal.ZERO));
                }
                if (earlier.size() < MIN_MONTHS) {
                    continue;
                }
                var usual = median(earlier);
                var total = totals.getOrDefault(month, BigDecimal.ZERO);
                var increase = total.subtract(usual);
                // Nothing can be a percentage above zero.
                if (usual.signum() > 0 && increase.compareTo(limits.increaseMinAmount()) >= 0
                        && increase.movePointRight(2).compareTo(usual.multiply(limits.increasePercentage())) > 0) {
                    var first = category.getFirst();
                    findings.add(new Finding(AlertRule.SPENDING_INCREASE,
                            fingerprint(AlertRule.SPENDING_INCREASE, first.categoryId(), month),
                            AlertRecordType.EXPENSE_CATEGORY, first.categoryId(), month.atDay(1),
                            month.equals(lastComplete),
                            Map.of("category", first.categoryName(), "month", month.toString(),
                                    "amount", total.toPlainString(), "usual", usual.toPlainString(),
                                    "basedOn", String.valueOf(earlier.size()))));
                }
            }
        }
        return findings;
    }

    static List<Finding> overdueInvoices(List<OverdueInvoice> invoices) {
        return invoices.stream().map(i -> new Finding(AlertRule.OVERDUE_INVOICE,
                fingerprint(AlertRule.OVERDUE_INVOICE, i.id()), AlertRecordType.INVOICE, i.id(), i.dueDate(), true,
                Map.of("invoiceNumber", i.number(), "customer", i.customerName(), "dueDate", i.dueDate().toString(),
                        "amount", i.outstanding().toPlainString()))).toList();
    }

    /** {@code paid} has the last invoices of each customer, newest first, and no more than the rule looks at. */
    static List<Finding> repeatedDelays(List<PaidInvoice> paid, Thresholds limits) {
        var findings = new ArrayList<Finding>();
        for (var invoices : paid.stream().collect(groupingBy(PaidInvoice::customerId, LinkedHashMap::new,
                toList())).values()) {
            var late = invoices.stream()
                    .filter(i -> ChronoUnit.DAYS.between(i.dueDate(), i.paidOn()) > limits.delayDays()).toList();
            if (late.size() >= limits.delayMinLate()) {
                var latest = late.getFirst();
                // With the latest late invoice, so an alert that was dismissed returns after another late payment.
                findings.add(new Finding(AlertRule.REPEATED_DELAY,
                        fingerprint(AlertRule.REPEATED_DELAY, latest.customerId(), latest.id()),
                        AlertRecordType.CONTACT, latest.customerId(), latest.paidOn(), true,
                        Map.of("customer", latest.customerName(), "late", String.valueOf(late.size()),
                                "basedOn", String.valueOf(invoices.size()),
                                "days", String.valueOf(limits.delayDays()))));
            }
        }
        return findings;
    }

    /** Compares each expense with the closest earlier one. The later of the two may be the mistake. */
    static List<Finding> possibleDuplicates(List<PastExpense> expenses, Thresholds limits, LocalDate from,
            LocalDate today) {
        var findings = new ArrayList<Finding>();
        var lastSeen = new HashMap<String, PastExpense>();
        for (var expense : expenses) {
            if (expense.vendorId() == null) {
                continue;
            }
            var earlier = lastSeen.put(expense.vendorId() + " " + expense.amount(), expense);
            if (earlier == null || expense.date().isBefore(from)
                    || ChronoUnit.DAYS.between(earlier.date(), expense.date()) > limits.duplicateDays()) {
                continue;
            }
            // Sorted, so the pair stays the same if one of the dates is corrected.
            var pair = Stream.of(earlier.id(), expense.id()).sorted().toList();
            findings.add(new Finding(AlertRule.POSSIBLE_DUPLICATE,
                    fingerprint(AlertRule.POSSIBLE_DUPLICATE, pair.get(0), pair.get(1), expense.amount()),
                    AlertRecordType.EXPENSE, expense.id(), expense.date(), isRecent(expense.date(), today),
                    Map.of("description", expense.description(), "date", expense.date().toString(),
                            "otherId", earlier.id().toString(), "otherDescription", earlier.description(),
                            "otherDate", earlier.date().toString(), "amount", expense.amount().toPlainString(),
                            "vendor", Objects.requireNonNull(expense.vendorName()))));
        }
        return findings;
    }

    /** Only this month and the last one raise new alerts. A category over its limit is no longer near it. */
    static List<Finding> budgets(List<BudgetUse> uses, LocalDate today) {
        var firstRecent = YearMonth.from(today).minusMonths(1);
        var findings = new ArrayList<Finding>();
        for (var use : uses) {
            if (use.level() != Level.NEAR && use.level() != Level.OVER) {
                continue;
            }
            var rule = use.level() == Level.OVER ? AlertRule.BUDGET_OVER : AlertRule.BUDGET_NEAR;
            var limit = Objects.requireNonNull(use.limit());
            // With the limit, so an alert that was dismissed returns if the limit changes.
            findings.add(new Finding(rule, fingerprint(rule, use.categoryId(), use.month(), limit),
                    AlertRecordType.EXPENSE_CATEGORY, use.categoryId(), use.month().atDay(1),
                    !use.month().isBefore(firstRecent),
                    Map.of("category", use.categoryName(), "month", use.month().toString(),
                            "amount", use.spent().toPlainString(), "limit", limit.toPlainString(),
                            "percentage", Objects.requireNonNull(use.percentage()))));
        }
        return findings;
    }

    static BigDecimal median(List<BigDecimal> values) {
        var sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle)
                : sorted.get(middle - 1).add(sorted.get(middle)).divide(TWO);
    }

    private static boolean isRecent(LocalDate date, LocalDate today) {
        return !date.isBefore(today.minusDays(RECENT_DAYS));
    }

    private static Iterable<List<PastExpense>> byCategory(List<PastExpense> expenses) {
        Map<UUID, List<PastExpense>> categories = new LinkedHashMap<>();
        expenses.forEach(e -> categories.computeIfAbsent(e.categoryId(), id -> new ArrayList<>()).add(e));
        return categories.values();
    }

    private static String fingerprint(AlertRule rule, Object... parts) {
        var text = new StringBuilder(rule.name());
        for (var part : parts) {
            text.append(':').append(part);
        }
        return text.toString();
    }
}
