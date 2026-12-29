package com.finguard.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.expenses.ExpenseHistory.MonthOfPayments;
import com.finguard.expenses.ExpenseHistory.UnpaidExpense;
import com.finguard.expenses.ExpensePlans.PlannedExpense;
import com.finguard.insights.internal.CashForecast.DelayBasis;
import com.finguard.insights.internal.CashForecast.Facts;
import com.finguard.insights.internal.CashForecast.Result;
import com.finguard.insights.internal.CashForecast.Week;
import com.finguard.invoicing.InvoiceHistory.OpenInvoice;
import com.finguard.invoicing.InvoiceHistory.PaidInvoice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** All expected amounts were worked out by hand. Today is Monday 28 December 2026, so February is weeks 6 to 9. */
class CashForecastTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-28");
    private static final UUID RAVI = UUID.randomUUID();
    private static final UUID MEERA = UUID.randomUUID();
    private static final UUID UTILITIES = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private BigDecimal cash = new BigDecimal("50000.00");
    private LocalDate today = TODAY;
    private LocalDate firstPaidOn = LocalDate.parse("2026-01-10");
    private final List<OpenInvoice> open = new ArrayList<>();
    private final List<PaidInvoice> paid = new ArrayList<>();
    private final List<UnpaidExpense> unpaid = new ArrayList<>();
    private final List<PlannedExpense> planned = new ArrayList<>();
    private final List<MonthOfPayments> payments = new ArrayList<>();

    @Test
    void aWholeForecastMatchesTheOneWorkedOutByHand() {
        // Ravi usually pays 10 days late. Meera has too few paid invoices, so the median of all five counts: 5 days.
        paidLate(RAVI, 5, 20, 10);
        paidLate(MEERA, 0, 0);
        owes(RAVI, "20000.50", "2027-01-05");
        owes(MEERA, "10000.00", "2026-12-28");
        owes(MEERA, "7000.00", "2026-12-27");
        owes(RAVI, "5000.00", "2027-03-20");
        bill(OTHER, "1000.00", "2026-12-01", false);
        bill(UTILITIES, "4000.00", "2026-12-30", false);
        bill(OTHER, "25000.00", "2026-12-31", true);
        plan("Insurance", "600.00", "2026-12-20");
        plan("Rent", "25000.00", "2027-01-05", "2027-02-05", "2027-03-05");
        usual(UTILITIES, "10000.00");
        payments.add(new MonthOfPayments(UTILITIES, "Utilities", YearMonth.of(2026, 12), new BigDecimal("3000.00")));

        var result = calculate();
        assertThat(column(result, Week::incoming)).containsExactly("10000.00", "0.00", "20000.50", "0.00", "0.00",
                "0.00", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00");
        assertThat(column(result, Week::incomingIfLater)).containsExactly("0.00", "0.00", "10000.00", "0.00",
                "20000.50", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00");
        assertThat(column(result, Week::known)).startsWith("30000.00", "0.00").endsWith("0.00");
        assertThat(column(result, Week::recurring)).containsExactly("600.00", "25000.00", "0.00", "0.00", "0.00",
                "25000.00", "0.00", "0.00", "0.00", "25000.00", "0.00", "0.00", "0.00");
        // Week 1: the ₹3,000 left of December, and 3 of the 31 days of January.
        assertThat(column(result, Week::estimated)).containsExactly("3967.74", "2258.07", "2258.06", "2258.07",
                "2258.06", "2500.00", "2500.00", "2500.00", "2500.00", "2258.06", "2258.07", "2258.06", "2258.07");
        assertThat(column(result, Week::position)).containsExactly("25432.26", "-1825.81", "15916.63", "13658.56",
                "11400.50", "-16099.50", "-18599.50", "-21099.50", "-23599.50", "-50857.56", "-53115.63",
                "-55373.69", "-57631.76");
        assertThat(column(result, Week::positionIfLater)).startsWith("15432.26", "-11825.81", "-4083.87",
                "-6341.94", "11400.50").endsWith("-57631.76");
        assertThat(result.weeks().getFirst().to()).isEqualTo("2027-01-03");
        assertThat(result.weeks().getLast().to()).isEqualTo("2027-03-28");
        assertThat(result.overdue()).extracting(OpenInvoice::outstanding).containsExactly(new BigDecimal("7000.00"));
        assertThat(result.missed()).extracting(PlannedExpense::description).containsExactly("Insurance");
        assertThat(result.months()).isEqualTo(6);
    }

    @Test
    void threePaidInvoicesAreNeededToKnowHowLateACustomerPays() {
        owes(RAVI, "100.00", "2027-01-05");
        paidLate(RAVI, 10, 10);
        assertThat(calculate().expected().getFirst()).satisfies(e -> {
            assertThat(e.basis()).isEqualTo(DelayBasis.DUE_DATE);
            assertThat(e.expectedOn()).isEqualTo("2027-01-05");
        });
        paidLate(MEERA, 30);
        assertThat(calculate().expected().getFirst().basis()).isEqualTo(DelayBasis.ALL_CUSTOMERS);
        paidLate(RAVI, 12);
        assertThat(calculate().expected().getFirst()).satisfies(e -> {
            assertThat(e.basis()).isEqualTo(DelayBasis.CUSTOMER);
            assertThat(e.expectedOn()).isEqualTo("2027-01-15");
        });
        // The median of 10, 10, 12 and 13 is 11, and of 10, 10, 13 and 13 it is 11.5: a later day is the safer guess.
        paidLate(RAVI, 13);
        assertThat(calculate().expected().getFirst().delayDays()).isEqualTo(11);
        paid.removeIf(i -> i.paidOn().equals(LocalDate.parse("2026-06-12")));
        paidLate(RAVI, 13);
        assertThat(calculate().expected().getFirst().delayDays()).isEqualTo(12);
    }

    @Test
    void someoneWhoPaysEarlyIsNeverExpectedInThePast() {
        paidLate(RAVI, -10, -10, -10);
        owes(RAVI, "100.00", "2027-01-03");
        owes(RAVI, "200.00", "2027-01-20");
        assertThat(calculate().expected()).extracting(e -> e.expectedOn().toString())
                .containsExactly("2026-12-28", "2027-01-10");
        assertThat(column(calculate(), Week::incoming)).startsWith("100.00", "200.00");
    }

    @Test
    void anInvoiceDueTodayCountsAndOneDueYesterdayDoesNot() {
        owes(RAVI, "1.00", "2026-12-28");
        owes(RAVI, "2.00", "2026-12-27");
        assertThat(column(calculate(), Week::incoming)).startsWith("1.00", "0.00");
        assertThat(calculate().overdue()).hasSize(1);
    }

    @Test
    void theLastDayIsTheNinetyFirst() {
        bill(OTHER, "1.00", "2027-03-28", false);
        bill(OTHER, "2.00", "2027-03-29", false);
        assertThat(column(calculate(), Week::known)).endsWith("0.00", "1.00");
    }

    @Test
    void threeCompleteMonthsAreNeededToEstimateSpending() {
        usual(UTILITIES, "10000.00");
        firstPaidOn = LocalDate.parse("2026-10-01");
        assertThat(calculate().months()).isZero();
        assertThat(calculate().usual()).isEmpty();
        assertThat(column(calculate(), Week::estimated)).containsOnly("0.00");
        firstPaidOn = LocalDate.parse("2026-09-30");
        assertThat(calculate().months()).isEqualTo(3);
        assertThat(calculate().usual().getFirst().perMonth()).isEqualTo("10000.00");
        firstPaidOn = null;
        assertThat(calculate().months()).isZero();
    }

    @Test
    void oneLargePurchaseDoesNotChangeTheUsualMonthAndEmptyMonthsCountAsZero() {
        month(OTHER, 6, "100.00");
        month(OTHER, 7, "200000.00");
        month(OTHER, 8, "300.00");
        month(OTHER, 9, "500.00");
        // June to November: 100, 200000, 300, 500, 0 and 0. The middle two are 100 and 300.
        assertThat(calculate().usual().getFirst().perMonth()).isEqualTo("200.00");
    }

    @Test
    void theUtilitiesExampleOfTheArchitecture() {
        usual(UTILITIES, "10000.00");
        month(UTILITIES, 12, "3000.00");
        bill(UTILITIES, "4000.00", "2026-12-31", false);
        // Only this month: January starts in the first week too, with 3 days.
        assertThat(firstWeekEstimate()).isEqualTo("3967.74");
        // An overdue bill is paid this month, so it uses up this month's estimate.
        bill(UTILITIES, "1000.00", "2026-11-20", false);
        assertThat(firstWeekEstimate()).isEqualTo("2967.74");
        // The bill of a recurring expense is not part of the usual spending.
        bill(UTILITIES, "9000.00", "2026-12-31", true);
        assertThat(firstWeekEstimate()).isEqualTo("2967.74");
        // Never below zero, and another month keeps its own estimate.
        bill(UTILITIES, "5000.00", "2026-12-31", false);
        assertThat(firstWeekEstimate()).isEqualTo("967.74");
        bill(UTILITIES, "10000.00", "2027-02-10", false);
        assertThat(column(calculate(), Week::estimated).subList(5, 10))
                .containsExactly("0.00", "0.00", "0.00", "0.00", "2258.06");
    }

    @Test
    void theWeeksOfAMonthAddUpToThePaisa() {
        usual(UTILITIES, "100.01");
        today = LocalDate.parse("2027-01-01");
        for (int back = 1; back <= 6; back++) {
            payments.add(new MonthOfPayments(UTILITIES, "Utilities", YearMonth.of(2027, 1).minusMonths(back),
                    new BigDecimal("100.01")));
        }
        payments.subList(0, 6).clear();
        // 1 January to 1 April: three whole months and one of 30 days, 3.33.
        assertThat(calculate().weeks().stream().map(Week::estimated).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualTo("303.36");
    }

    @Test
    void withoutABalanceThereIsOnlyNetMovement() {
        cash = null;
        bill(OTHER, "1.00", "2026-12-28", false);
        assertThat(calculate().weeks()).allSatisfy(week -> {
            assertThat(week.position()).isNull();
            assertThat(week.positionIfLater()).isNull();
        });
        assertThat(column(calculate(), Week::net)).startsWith("-1.00", "0.00");
    }

    private Result calculate() {
        return CashForecast.calculate(new Facts(today, cash, open, paid, unpaid, planned, payments, firstPaidOn));
    }

    private String firstWeekEstimate() {
        return column(calculate(), Week::estimated).getFirst();
    }

    private static List<String> column(Result result, Function<Week, BigDecimal> amount) {
        return result.weeks().stream().map(amount).map(BigDecimal::toString).toList();
    }

    private void owes(UUID customer, String amount, String dueDate) {
        open.add(new OpenInvoice(UUID.randomUUID(), "INV", customer, "Customer", LocalDate.parse(dueDate),
                new BigDecimal(amount)));
    }

    /** One paid invoice for each number of days, due on 31 May 2026. */
    private void paidLate(UUID customer, int... days) {
        var due = LocalDate.parse("2026-05-31");
        for (var late : days) {
            paid.add(new PaidInvoice(UUID.randomUUID(), customer, "Customer", due, due.plusDays(late)));
        }
    }

    private void bill(UUID category, String amount, String dueDate, boolean recurring) {
        unpaid.add(new UnpaidExpense(UUID.randomUUID(), category, new BigDecimal(amount), LocalDate.parse(dueDate),
                recurring));
    }

    private void plan(String description, String amount, String... dates) {
        for (var date : dates) {
            planned.add(new PlannedExpense(UUID.randomUUID(), description, new BigDecimal(amount),
                    LocalDate.parse(date)));
        }
    }

    /** The same amount in each of the last six complete months. */
    private void usual(UUID category, String amount) {
        for (int month = 6; month <= 11; month++) {
            month(category, month, amount);
        }
    }

    private void month(UUID category, int month, String amount) {
        payments.add(new MonthOfPayments(category, "Category", YearMonth.of(2026, month), new BigDecimal(amount)));
    }
}
