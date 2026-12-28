package com.finguard.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.expenses.ExpenseHistory.PastExpense;
import com.finguard.invoicing.InvoiceHistory.OverdueInvoice;
import com.finguard.invoicing.InvoiceHistory.PaidInvoice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Each rule just below, at and above each of its limits. */
class AnomalyRulesTest {

    private static final Thresholds LIMITS = new Thresholds(new BigDecimal("2.00"), 8, new BigDecimal("50.00"),
            new BigDecimal("5000.00"), 3, 5, 7, 3);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);
    private static final LocalDate FROM = TODAY.minusDays(AnomalyRules.RECENT_DAYS);
    private static final UUID TRAVEL = UUID.randomUUID();
    private static final UUID VENDOR = UUID.randomUUID();

    // Large expense

    @ParameterizedTest
    @CsvSource({"199.99, 0", "200.00, 0", "200.01, 1"})
    void aLargeExpenseIsOverTwiceTheMedian(String amount, int alerts) {
        assertThat(large(amounts("100", 8), amount)).hasSize(alerts);
    }

    @ParameterizedTest
    @CsvSource({"7, 0", "8, 1", "9, 1"})
    void aLargeExpenseNeedsEightEarlierOnes(int earlier, int alerts) {
        assertThat(large(amounts("100", earlier), "1000")).hasSize(alerts);
    }

    /** The median is 100 and the median deviation is 50, so the limit is 100 + 3 × 1.4826 × 50 = 322.39. */
    @ParameterizedTest
    @CsvSource({"322.38, 0", "322.39, 0", "322.40, 1"})
    void aLargeExpenseIsWellOutsideTheUsualSpread(String amount, int alerts) {
        assertThat(large(List.of("50", "50", "50", "100", "100", "150", "150", "150"), amount)).hasSize(alerts);
    }

    @Test
    void theExampleInTheArchitectureIsExplained() {
        var finding = large(amounts("12000", 14), "42000").getFirst();
        assertThat(AlertText.of(finding.rule(), finding.evidence())).isEqualTo(
                "“Checked” for ₹42,000 is 3.5× your usual ₹12,000 Travel expense, based on 14 earlier expenses.");
    }

    @Test
    void onlyEarlierExpensesOfTheSameCategoryAndTwelveMonthsShowWhatIsUsual() {
        var checked = expense(TRAVEL, null, "1000", TODAY.minusDays(20));
        // Later ones are not known yet when the expense is recorded.
        var later = new ArrayList<>(List.of(checked));
        later.addAll(Collections.nCopies(8, expense(TRAVEL, null, "100", TODAY.minusDays(19))));
        assertThat(AnomalyRules.largeExpenses(later, LIMITS, FROM, TODAY)).isEmpty();

        var otherCategory = new ArrayList<>(
                Collections.nCopies(8, expense(UUID.randomUUID(), null, "100", TODAY.minusDays(30))));
        otherCategory.add(checked);
        assertThat(AnomalyRules.largeExpenses(otherCategory, LIMITS, FROM, TODAY)).isEmpty();

        var firstDay = checked.date().minusMonths(12);
        for (int daysTooOld = 0; daysTooOld <= 1; daysTooOld++) {
            var old = new ArrayList<>(
                    Collections.nCopies(8, expense(TRAVEL, null, "100", firstDay.minusDays(daysTooOld))));
            old.add(checked);
            assertThat(AnomalyRules.largeExpenses(old, LIMITS, FROM, TODAY)).hasSize(1 - daysTooOld);
        }
    }

    /** Older ones are still found when an open alert needs them, but raise nothing new. */
    @ParameterizedTest
    @CsvSource({"89, true", "90, true", "91, false"})
    void anExpenseIsRecentForNinetyDays(int daysAgo, boolean recent) {
        var date = TODAY.minusDays(daysAgo);
        var expenses = new ArrayList<>(Collections.nCopies(8, expense(TRAVEL, VENDOR, "100", date.minusDays(30))));
        expenses.add(expense(TRAVEL, VENDOR, "1000", date.minusDays(1)));
        expenses.add(expense(TRAVEL, VENDOR, "1000", date));
        assertThat(AnomalyRules.largeExpenses(expenses, LIMITS, date, TODAY)).singleElement()
                .extracting(Finding::recent).isEqualTo(recent);
        assertThat(AnomalyRules.possibleDuplicates(expenses, LIMITS, date, TODAY)).singleElement()
                .extracting(Finding::recent).isEqualTo(recent);
        assertThat(AnomalyRules.largeExpenses(expenses, LIMITS, date.plusDays(1), TODAY)).isEmpty();
    }

    // Spending increase

    @ParameterizedTest
    @CsvSource({"29999.99, 0", "30000.00, 0", "30000.01, 1"})
    void spendingIncreasesByOverHalf(String november, int alerts) {
        assertThat(increases(november, "20000", "20000", "20000")).hasSize(alerts);
    }

    @ParameterizedTest
    @CsvSource({"5999.99, 0", "6000.00, 1", "6000.01, 1"})
    void spendingIncreasesByAtLeastTheMinimumAmount(String november, int alerts) {
        assertThat(increases(november, "1000", "1000", "1000")).hasSize(alerts);
    }

    @Test
    void anIncreaseNeedsThreeEarlierMonthsAndUsesAtMostSix() {
        assertThat(increases("50000", "10000", "10000")).isEmpty();
        assertThat(increases("50000", "10000", "10000", "10000").getFirst().evidence()).containsEntry("basedOn", "3");
        // The seventh month back would change the median of 10000.
        var finding = increases("50000", "10000", "10000", "10000", "20000", "20000", "10000", "90000").getFirst();
        assertThat(finding.evidence()).containsEntry("basedOn", "6").containsEntry("usual", "10000");
        assertThat(AlertText.of(finding.rule(), finding.evidence())).isEqualTo("Travel spending in November 2026 was "
                + "₹50,000, which is 400% above your usual ₹10,000 a month, based on 6 earlier months.");
    }

    @Test
    void monthsWithoutSpendingCountAsZero() {
        // October and September are empty and August is 10000: the median is zero, so there is no percentage.
        assertThat(increases("50000", "0", "0", "10000")).isEmpty();
        assertThat(increases("50000", "0", "10000", "10000").getFirst().evidence()).containsEntry("usual", "10000");
    }

    @Test
    void onlyTheLastCompleteMonthRaisesAnAlert() {
        var expenses = new ArrayList<PastExpense>();
        for (int month = 6; month <= 9; month++) {
            expenses.add(expense(TRAVEL, null, "10000", LocalDate.of(2026, month, 15)));
        }
        expenses.add(expense(TRAVEL, null, "50000", LocalDate.of(2026, 10, 31)));
        expenses.add(expense(TRAVEL, null, "90000", LocalDate.of(2026, 11, 1)));
        assertThat(months(expenses, LocalDate.of(2026, 10, 31))).isEmpty();
        assertThat(months(expenses, LocalDate.of(2026, 11, 1))).containsExactly("2026-10 true");
        assertThat(months(expenses, LocalDate.of(2026, 11, 30))).containsExactly("2026-10 true");
        assertThat(months(expenses, LocalDate.of(2026, 12, 1))).containsExactly("2026-10 false", "2026-11 true");
    }

    // Overdue invoice

    @Test
    void everyOverdueInvoiceIsExplained() {
        var id = UUID.randomUUID();
        var finding = AnomalyRules.overdueInvoices(List.of(new OverdueInvoice(id, "INV/26-27/0004", "Ravi",
                LocalDate.of(2026, 12, 15), new BigDecimal("1234567.50")))).getFirst();
        assertThat(finding.recordId()).isEqualTo(id);
        assertThat(finding.recent()).isTrue();
        assertThat(AlertText.of(finding.rule(), finding.evidence())).isEqualTo(
                "Invoice INV/26-27/0004 to Ravi was due on 15 Dec 2026, and ₹12,34,567.50 is still owed.");
    }

    // Repeated delay

    @ParameterizedTest
    @CsvSource({"6, 0", "7, 0", "8, 1"})
    void aDelayIsOverSevenDays(int days, int alerts) {
        assertThat(delays(days, days, days)).hasSize(alerts);
    }

    @Test
    void threeOfTheLastFivePaidInvoicesMustBeLate() {
        assertThat(delays(30, 30)).isEmpty();
        assertThat(delays(30, 30, 0, 0, 0)).isEmpty();
        assertThat(delays(0, 30, 0, 30, 30)).hasSize(1);
        assertThat(delays(30, 30, 30, 30, 30)).hasSize(1);
        var finding = delays(0, 30, -5, 30, 30).getFirst();
        assertThat(AlertText.of(finding.rule(), finding.evidence()))
                .isEqualTo("Ravi paid 3 of their last 5 paid invoices more than 7 days late.");
    }

    @Test
    void customersAreJudgedSeparately() {
        var paid = new ArrayList<>(paid(UUID.randomUUID(), 30, 30));
        paid.addAll(paid(UUID.randomUUID(), 30, 30));
        assertThat(AnomalyRules.repeatedDelays(paid, LIMITS)).isEmpty();
    }

    // Possible duplicate

    @ParameterizedTest
    @CsvSource({"0, 1", "2, 1", "3, 1", "4, 0"})
    void aDuplicateIsWithinThreeDays(int days, int alerts) {
        assertThat(duplicates(expense(TRAVEL, VENDOR, "500.00", TODAY.minusDays(10 + days)),
                expense(TRAVEL, VENDOR, "500.00", TODAY.minusDays(10)))).hasSize(alerts);
    }

    @Test
    void aDuplicateHasTheSameVendorAndAmount() {
        var first = expense(TRAVEL, VENDOR, "500.00", TODAY);
        assertThat(duplicates(first, expense(TRAVEL, VENDOR, "500.01", TODAY))).isEmpty();
        assertThat(duplicates(first, expense(TRAVEL, UUID.randomUUID(), "500.00", TODAY))).isEmpty();
        assertThat(duplicates(expense(TRAVEL, null, "500.00", TODAY), expense(TRAVEL, null, "500.00", TODAY)))
                .isEmpty();
        // The category can be the mistake, so it may differ.
        var second = expense(UUID.randomUUID(), VENDOR, "500.00", TODAY);
        var finding = duplicates(first, second).getFirst();
        assertThat(finding.recordId()).isEqualTo(second.id());
        assertThat(finding.evidence()).containsEntry("otherId", first.id().toString());
        assertThat(AlertText.of(finding.rule(), finding.evidence())).isEqualTo("“Checked” on 28 Dec 2026 and "
                + "“Checked” on 28 Dec 2026 are both ₹500 to Meera. One of them may be a duplicate.");
        // The order of the two does not matter for recognising the pair.
        assertThat(duplicates(second, first).getFirst().fingerprint()).isEqualTo(finding.fingerprint());
    }

    @Test
    void theMedianOfAnEvenNumberIsHalfway() {
        assertThat(AnomalyRules.median(List.of(new BigDecimal("3.01"), new BigDecimal("1"), new BigDecimal("2"),
                new BigDecimal("9")))).isEqualByComparingTo("2.505");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"0.50 | ₹0.50", "999.00 | ₹999", "1000 | ₹1,000", "99999.995 | ₹1,00,000",
            "123456789.10 | ₹12,34,56,789.10"})
    void rupeesUseIndianGrouping(String amount, String text) {
        assertThat(AlertText.rupees(amount)).isEqualTo(text);
    }

    private static List<String> amounts(String amount, int count) {
        return Collections.nCopies(count, amount);
    }

    private static List<Finding> large(List<String> earlier, String amount) {
        var expenses = new ArrayList<PastExpense>();
        earlier.forEach(a -> expenses.add(expense(TRAVEL, null, a, TODAY.minusDays(120))));
        expenses.add(expense(TRAVEL, null, amount, TODAY));
        return AnomalyRules.largeExpenses(expenses, LIMITS, FROM, TODAY);
    }

    /** {@code earlier} starts with October and goes back in time. */
    private static List<Finding> increases(String november, String... earlier) {
        var expenses = new ArrayList<PastExpense>();
        for (int i = earlier.length; i > 0; i--) {
            if (!earlier[i - 1].equals("0")) {
                expenses.add(expense(TRAVEL, null, earlier[i - 1], LocalDate.of(2026, 11, 10).minusMonths(i)));
            }
        }
        expenses.add(expense(TRAVEL, null, november, LocalDate.of(2026, 11, 30)));
        return AnomalyRules.spendingIncreases(expenses, LIMITS, LocalDate.of(2026, 11, 1), TODAY);
    }

    private static List<String> months(List<PastExpense> expenses, LocalDate today) {
        return AnomalyRules.spendingIncreases(expenses, LIMITS, LocalDate.of(2026, 10, 1), today).stream()
                .map(f -> f.evidence().get("month") + " " + f.recent()).toList();
    }

    private static List<Finding> delays(int... daysLate) {
        return AnomalyRules.repeatedDelays(paid(UUID.randomUUID(), daysLate), LIMITS);
    }

    private static List<PaidInvoice> paid(UUID customer, int... daysLate) {
        var invoices = new ArrayList<PaidInvoice>();
        for (int late : daysLate) {
            invoices.add(new PaidInvoice(UUID.randomUUID(), customer, "Ravi", TODAY.minusDays(late), TODAY));
        }
        return invoices;
    }

    private static List<Finding> duplicates(PastExpense... expenses) {
        return AnomalyRules.possibleDuplicates(List.of(expenses), LIMITS, FROM, TODAY);
    }

    private static PastExpense expense(UUID category, UUID vendor, String amount, LocalDate date) {
        return new PastExpense(UUID.randomUUID(), category, "Travel", vendor, vendor == null ? null : "Meera",
                "Checked", new BigDecimal(amount), date);
    }
}
