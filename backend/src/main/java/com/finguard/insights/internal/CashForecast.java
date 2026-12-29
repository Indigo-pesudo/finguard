package com.finguard.insights.internal;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;

import com.finguard.expenses.ExpenseHistory.MonthOfPayments;
import com.finguard.expenses.ExpenseHistory.UnpaidExpense;
import com.finguard.expenses.ExpensePlans.PlannedExpense;
import com.finguard.invoicing.InvoiceHistory.OpenInvoice;
import com.finguard.invoicing.InvoiceHistory.PaidInvoice;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The 13-week cash forecast from section 11 of docs/architecture.md, without a database or a clock. The first week
 * starts today.
 *
 * <p>Money out is in three groups. They do not overlap as long as bills are linked to their recurring expense: a bill
 * counts as known, a recurring expense counts only while its month has no bill, and the estimate is only what is left of a usual month after the bills of that month.
 */
final class CashForecast {

    static final int WEEKS = 13;
    /** The second scenario: every customer pays this much later than expected. */
    static final int LATER_DAYS = 14;
    /** Older payments say less about how a customer pays today. */
    static final int PAID_PER_CUSTOMER = 10;
    static final int MAX_MONTHS = 6;

    private static final int MIN_PAID = 3;
    private static final int MIN_MONTHS = 3;

    /** Why an invoice is expected on its date. */
    enum DelayBasis {
        /** How late this customer usually pays. */
        CUSTOMER,
        /** How late all customers usually pay, because this one has paid too few invoices. */
        ALL_CUSTOMERS,
        /** There are too few paid invoices to know. */
        DUE_DATE
    }

    /**
     * What is known today.
     *
     * @param cash what the business has now, or null when no balance was entered
     * @param paid the last {@link #PAID_PER_CUSTOMER} paid invoices of each customer
     * @param planned due dates of recurring expenses without a bill, also those that have passed
     * @param payments by category and month, without recurring expenses, from {@link #MAX_MONTHS} months ago
     * @param firstPaidOn when the business first recorded paying an expense
     */
    record Facts(LocalDate today, @Nullable BigDecimal cash, List<OpenInvoice> open, List<PaidInvoice> paid,
            List<UnpaidExpense> unpaid, List<PlannedExpense> planned, List<MonthOfPayments> payments,
            @Nullable LocalDate firstPaidOn) {

        LocalDate lastDay() {
            return CashForecast.lastDay(today);
        }
    }

    /** {@code position} is the cash at the end of the week, or null without a balance. */
    record Week(LocalDate from, LocalDate to, BigDecimal incoming, BigDecimal incomingIfLater, BigDecimal known,
            BigDecimal recurring, BigDecimal estimated, BigDecimal net, BigDecimal netIfLater,
            @Nullable BigDecimal position, @Nullable BigDecimal positionIfLater) {
    }

    record ExpectedInvoice(OpenInvoice invoice, LocalDate expectedOn, int delayDays, DelayBasis basis) {
    }

    record UsualSpending(UUID categoryId, String categoryName, BigDecimal perMonth) {
    }

    /**
     * @param expected invoices that are not overdue, also those expected after the last week
     * @param overdue too uncertain to count
     * @param missed recurring expenses whose due date passed without a bill. They count in the first week
     * @param months complete months that the usual spending is based on. Zero when there are too few to estimate
     */
    record Result(List<Week> weeks, List<ExpectedInvoice> expected, List<OpenInvoice> overdue,
            List<PlannedExpense> missed, int months, List<UsualSpending> usual) {
    }

    private CashForecast() {
    }

    static LocalDate lastDay(LocalDate today) {
        return today.plusDays(WEEKS * 7L - 1);
    }

    static Result calculate(Facts facts) {
        var today = facts.today();
        var expected = expected(facts);
        var incoming = new Weekly(today);
        var incomingIfLater = new Weekly(today);
        for (var invoice : expected) {
            incoming.add(invoice.expectedOn(), invoice.invoice().outstanding());
            incomingIfLater.add(invoice.expectedOn().plusDays(LATER_DAYS), invoice.invoice().outstanding());
        }
        var known = new Weekly(today);
        facts.unpaid().forEach(e -> known.add(notBefore(today, e.dueDate()), e.amount()));
        var recurring = new Weekly(today);
        facts.planned().forEach(p -> recurring.add(notBefore(today, p.dueOn()), p.amount()));
        var months = usualMonths(facts);
        var usual = usualSpending(facts, months);
        var estimated = estimated(facts, usual);

        var weeks = new ArrayList<Week>();
        var position = facts.cash();
        var positionIfLater = facts.cash();
        for (int i = 0; i < WEEKS; i++) {
            var out = known.of(i).add(recurring.of(i)).add(estimated.of(i));
            var net = incoming.of(i).subtract(out);
            var netIfLater = incomingIfLater.of(i).subtract(out);
            position = position == null ? null : position.add(net);
            positionIfLater = positionIfLater == null ? null : positionIfLater.add(netIfLater);
            weeks.add(new Week(today.plusDays(i * 7L), today.plusDays(i * 7L + 6), incoming.of(i),
                    incomingIfLater.of(i), known.of(i), recurring.of(i), estimated.of(i), net, netIfLater, position,
                    positionIfLater));
        }
        return new Result(weeks, expected, facts.open().stream().filter(i -> i.dueDate().isBefore(today)).toList(),
                facts.planned().stream().filter(p -> p.dueOn().isBefore(today)).toList(), months.size(), usual);
    }

    private static List<ExpectedInvoice> expected(Facts facts) {
        var byCustomer = facts.paid().stream().collect(groupingBy(PaidInvoice::customerId));
        var ofAll = usualDelay(facts.paid());
        return facts.open().stream().filter(i -> !i.dueDate().isBefore(facts.today())).map(invoice -> {
            var ofCustomer = usualDelay(byCustomer.getOrDefault(invoice.customerId(), List.of()));
            var delay = ofCustomer != null ? ofCustomer : ofAll != null ? ofAll : 0;
            var basis = ofCustomer != null ? DelayBasis.CUSTOMER
                    : ofAll != null ? DelayBasis.ALL_CUSTOMERS : DelayBasis.DUE_DATE;
            // Someone who usually pays early can no longer do so in the past.
            return new ExpectedInvoice(invoice, notBefore(facts.today(), invoice.dueDate().plusDays(delay)), delay,
                    basis);
        }).toList();
    }

    /** The median number of days after the due date, or null with too few invoices. Half a day becomes a later day. */
    private static @Nullable Integer usualDelay(List<PaidInvoice> paid) {
        if (paid.size() < MIN_PAID) {
            return null;
        }
        return AnomalyRules.median(paid.stream()
                .map(i -> BigDecimal.valueOf(ChronoUnit.DAYS.between(i.dueDate(), i.paidOn()))).toList())
                .setScale(0, RoundingMode.CEILING).intValueExact();
    }

    /** The last complete months since the business began to record payments. Empty when there are too few. */
    private static List<YearMonth> usualMonths(Facts facts) {
        if (facts.firstPaidOn() == null) {
            return List.of();
        }
        var first = YearMonth.from(facts.firstPaidOn());
        var months = new ArrayList<YearMonth>();
        for (int back = 1; back <= MAX_MONTHS; back++) {
            var month = YearMonth.from(facts.today()).minusMonths(back);
            if (!month.isBefore(first)) {
                months.add(month);
            }
        }
        return months.size() < MIN_MONTHS ? List.of() : months;
    }

    /** The median month of each category. A month without payments counts as zero. */
    private static List<UsualSpending> usualSpending(Facts facts, List<YearMonth> months) {
        if (months.isEmpty()) {
            return List.of();
        }
        var usual = new ArrayList<UsualSpending>();
        for (var category : facts.payments().stream()
                .collect(groupingBy(MonthOfPayments::categoryId, LinkedHashMap::new, toList()))
                .values()) {
            var totals = new HashMap<YearMonth, BigDecimal>();
            category.forEach(p -> totals.put(p.month(), p.amount()));
            var perMonth = Money.round(AnomalyRules.median(
                    months.stream().map(m -> totals.getOrDefault(m, BigDecimal.ZERO)).toList()));
            if (perMonth.signum() > 0) {
                usual.add(new UsualSpending(category.getFirst().categoryId(), category.getFirst().categoryName(),
                        perMonth));
            }
        }
        return usual;
    }

    /** What is left of each usual month, spread evenly over the days that are left of it. */
    private static Weekly estimated(Facts facts, List<UsualSpending> usual) {
        var today = facts.today();
        var committed = committed(facts);
        var estimated = new Weekly(today);
        for (var category : usual) {
            for (var month = YearMonth.from(today); !month.isAfter(YearMonth.from(facts.lastDay()));
                    month = month.plusMonths(1)) {
                var left = category.perMonth().subtract(
                        committed.getOrDefault(new CategoryMonth(category.categoryId(), month), BigDecimal.ZERO));
                if (left.signum() > 0) {
                    estimated.spread(left, notBefore(today, month.atDay(1)), month.atEndOfMonth());
                }
            }
        }
        return estimated;
    }

    private record CategoryMonth(UUID categoryId, YearMonth month) {
    }

    /** Already paid, or to be paid as a known bill, in each month. An overdue bill is paid this month. */
    private static Map<CategoryMonth, BigDecimal> committed(Facts facts) {
        var committed = new HashMap<CategoryMonth, BigDecimal>();
        facts.payments().forEach(p ->
                committed.merge(new CategoryMonth(p.categoryId(), p.month()), p.amount(), BigDecimal::add));
        facts.unpaid().stream().filter(e -> !e.recurring()).forEach(e -> committed.merge(
                new CategoryMonth(e.categoryId(), YearMonth.from(notBefore(facts.today(), e.dueDate()))), e.amount(),
                BigDecimal::add));
        return committed;
    }

    private static LocalDate notBefore(LocalDate first, LocalDate date) {
        return date.isBefore(first) ? first : date;
    }

    /** One amount per week. Anything after the last week is left out. */
    private static final class Weekly {

        private final LocalDate start;
        private final BigDecimal[] amounts = new BigDecimal[WEEKS];

        Weekly(LocalDate start) {
            this.start = start;
            Arrays.fill(amounts, Money.ZERO);
        }

        BigDecimal of(int week) {
            return amounts[week];
        }

        void add(LocalDate date, BigDecimal amount) {
            var week = ChronoUnit.DAYS.between(start, date) / 7;
            if (week < WEEKS) {
                amounts[(int) week] = amounts[(int) week].add(amount);
            }
        }

        /** Rounds the running total, not each week, so that the weeks of a whole period add up to the amount. */
        void spread(BigDecimal amount, LocalDate from, LocalDate to) {
            var days = ChronoUnit.DAYS.between(from, to) + 1;
            var before = Money.ZERO;
            for (int week = 0; week < WEEKS; week++) {
                var elapsed = Math.clamp(ChronoUnit.DAYS.between(from, start.plusDays((week + 1) * 7L)), 0, days);
                var total = amount.multiply(BigDecimal.valueOf(elapsed))
                        .divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
                amounts[week] = amounts[week].add(total.subtract(before));
                before = total;
            }
        }
    }
}
