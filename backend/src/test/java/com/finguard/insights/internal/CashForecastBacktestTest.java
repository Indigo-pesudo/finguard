package com.finguard.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.expenses.ExpenseHistory.MonthOfPayments;
import com.finguard.insights.internal.CashForecast.Facts;
import com.finguard.insights.internal.CashForecast.Week;
import com.finguard.invoicing.InvoiceHistory.OpenInvoice;
import com.finguard.invoicing.InvoiceHistory.PaidInvoice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Goes back to a day, hides everything after it, forecasts, and compares with what then happened. The two years of
 * records are invented, many times over, so this proves that the method works as intended, not how accurate it is for a real business.
 */
class CashForecastBacktestTest {

    private static final LocalDate START = LocalDate.parse("2025-01-01");
    private static final int DAYS = 730;
    private static final int HISTORIES = 20;
    private static final UUID CATEGORY = UUID.randomUUID();

    private record Invoice(UUID customer, LocalDate issuedOn, LocalDate dueDate, LocalDate paidOn, BigDecimal amount) {
    }

    private record Payment(LocalDate paidOn, BigDecimal amount) {
    }

    private final List<Invoice> invoices = new ArrayList<>();
    private final List<Payment> payments = new ArrayList<>();

    @Test
    void usualDelaysAndUsualMonthsForecastBetterThanSimplerGuesses() {
        double received = 0;
        double error = 0;
        double errorOfDueDates = 0;
        double spent = 0;
        double spendingError = 0;
        double spendingErrorOfAverage = 0;
        double spendingBias = 0;
        int forecasts = 0;
        // One history is mostly luck, so there are many. The numbers make them the same on every run.
        for (int history = 0; history < HISTORIES; history++) {
            invent(new Random(history));
            for (var day = START.plusMonths(8); !day.isAfter(START.plusDays(DAYS - 91)); day = day.plusWeeks(2)) {
                var weeks = forecast(day, true);
                var dueDates = forecast(day, false);
                var actual = actualIncoming(day);
                for (int week = 0; week < CashForecast.WEEKS; week++) {
                    error += Math.abs(weeks.get(week).incoming().doubleValue() - actual[week]);
                    errorOfDueDates += Math.abs(dueDates.get(week).incoming().doubleValue() - actual[week]);
                    received += actual[week];
                }
                var estimate = weeks.stream().mapToDouble(w -> w.estimated().doubleValue()).sum();
                var really = spentBetween(day, CashForecast.lastDay(day));
                // The same days, from the average of the last six complete months.
                var month = day.withDayOfMonth(1);
                var average = spentBetween(month.minusMonths(6).minusDays(1), month.minusDays(1)) / 182.5 * 91;
                spendingError += Math.abs(estimate - really);
                spendingErrorOfAverage += Math.abs(average - really);
                spendingBias += estimate - really;
                spent += really;
                forecasts++;
            }
        }
        System.out.printf("Backtest of %d forecasts. Money in, by week: %.0f%% wrong, or %.0f%% with due dates only. "
                + "Other spending, over 13 weeks: %.0f%% wrong, or %.0f%% with an average; %.1f%% too high overall.%n",
                forecasts, 100 * error / received, 100 * errorOfDueDates / received, 100 * spendingError / spent,
                100 * spendingErrorOfAverage / spent, 100 * spendingBias / spent);
        assertThat(error).isLessThan(errorOfDueDates * 0.75);
        assertThat(spendingError).isLessThan(spendingErrorOfAverage * 0.75);
        assertThat(spendingError / spent).isLessThan(0.2);
        assertThat(Math.abs(spendingBias / spent)).isLessThan(0.05);
    }

    /** After the first day, up to and including the last. */
    private double spentBetween(LocalDate after, LocalDate last) {
        return payments.stream().filter(p -> p.paidOn().isAfter(after) && !p.paidOn().isAfter(last))
                .mapToDouble(p -> p.amount().doubleValue()).sum();
    }

    /** Four customers who pay 0, 10, 20 and 35 days late, give or take 4, and small costs with one large purchase. */
    private void invent(Random random) {
        invoices.clear();
        payments.clear();
        for (var usualDelay : new int[] {0, 10, 20, 35}) {
            var customer = UUID.randomUUID();
            for (int day = random.nextInt(9); day < DAYS; day += 6 + random.nextInt(7)) {
                var issuedOn = START.plusDays(day);
                var dueDate = issuedOn.plusDays(30);
                invoices.add(new Invoice(customer, issuedOn, dueDate,
                        dueDate.plusDays(usualDelay - 4 + random.nextInt(9)), amount(random, 5000, 20000)));
            }
        }
        for (int day = 0; day < DAYS; day += 1 + random.nextInt(5)) {
            payments.add(new Payment(START.plusDays(day), amount(random, 200, 2000)));
        }
        payments.add(new Payment(LocalDate.parse("2025-07-10"), new BigDecimal("200000.00")));
    }

    private static BigDecimal amount(Random random, int from, int to) {
        return BigDecimal.valueOf(100L * from + random.nextInt(100 * (to - from)), 2);
    }

    /** Uses only what was known at the end of {@code day}. */
    private List<Week> forecast(LocalDate day, boolean withDelays) {
        var open = invoices.stream().filter(i -> !i.issuedOn().isAfter(day) && i.paidOn().isAfter(day))
                .map(i -> new OpenInvoice(UUID.randomUUID(), "INV", i.customer(), "Customer", i.dueDate(), i.amount()))
                .toList();
        var paid = invoices.stream().filter(i -> !i.paidOn().isAfter(day))
                .collect(Collectors.groupingBy(Invoice::customer)).values().stream()
                .flatMap(ofOne -> ofOne.stream().sorted(Comparator.comparing(Invoice::paidOn).reversed())
                        .limit(CashForecast.PAID_PER_CUSTOMER))
                .map(i -> new PaidInvoice(UUID.randomUUID(), i.customer(), "Customer", i.dueDate(), i.paidOn()))
                .toList();
        var months = new TreeMap<YearMonth, BigDecimal>();
        payments.stream().filter(p -> !p.paidOn().isAfter(day))
                .forEach(p -> months.merge(YearMonth.from(p.paidOn()), p.amount(), BigDecimal::add));
        return CashForecast.calculate(new Facts(day, null, open, withDelays ? paid : List.of(), List.of(), List.of(),
                months.entrySet().stream()
                        .map(m -> new MonthOfPayments(CATEGORY, "Other", m.getKey(), m.getValue())).toList(),
                START)).weeks();
    }

    /** What then came in for invoices that were open and not overdue on {@code day}, by week. */
    private double[] actualIncoming(LocalDate day) {
        var weeks = new double[CashForecast.WEEKS];
        for (var invoice : invoices) {
            var week = ChronoUnit.DAYS.between(day, invoice.paidOn()) / 7;
            if (!invoice.issuedOn().isAfter(day) && invoice.paidOn().isAfter(day) && !invoice.dueDate().isBefore(day)
                    && week < weeks.length) {
                weeks[(int) week] += invoice.amount().doubleValue();
            }
        }
        return weeks;
    }
}
