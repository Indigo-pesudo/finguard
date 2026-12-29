package com.finguard.insights.internal;

import com.finguard.expenses.ExpenseHistory;
import com.finguard.expenses.ExpensePlans;
import com.finguard.insights.internal.CashForecast.Facts;
import com.finguard.insights.internal.CashForecast.Week;
import com.finguard.insights.internal.ForecastResponse.ExpectedInvoiceResponse;
import com.finguard.insights.internal.ForecastResponse.ForecastWeek;
import com.finguard.insights.internal.ForecastResponse.LowestPosition;
import com.finguard.insights.internal.ForecastResponse.MissedExpense;
import com.finguard.insights.internal.ForecastResponse.OverdueInvoiceResponse;
import com.finguard.insights.internal.ForecastResponse.StartingCash;
import com.finguard.insights.internal.ForecastResponse.UsualCategory;
import com.finguard.invoicing.InvoiceHistory;
import com.finguard.invoicing.InvoiceHistory.OpenInvoice;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Collects what the forecast needs and lets {@link CashForecast} calculate it. Nothing is stored. */
@Service
class ForecastService {

    private final CashBalances balances;
    private final InvoiceHistory invoices;
    private final ExpenseHistory expenses;
    private final ExpensePlans plans;
    private final Clock clock;

    ForecastService(CashBalances balances, InvoiceHistory invoices, ExpenseHistory expenses, ExpensePlans plans,
            Clock clock) {
        this.balances = balances;
        this.invoices = invoices;
        this.expenses = expenses;
        this.plans = plans;
        this.clock = clock;
    }

    /** Every query sees the same moment, so a payment recorded meanwhile cannot count twice or not at all. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ForecastResponse forecast(UUID organizationId) {
        var today = BusinessDates.today(clock);
        var cash = startingCash(organizationId);
        var result = CashForecast.calculate(new Facts(today, cash == null ? null : new BigDecimal(cash.now()),
                invoices.open(organizationId), invoices.lastPaid(organizationId, CashForecast.PAID_PER_CUSTOMER),
                expenses.unpaid(organizationId), plans.withoutBill(organizationId, CashForecast.lastDay(today)),
                expenses.paidByMonth(organizationId, today.minusMonths(CashForecast.MAX_MONTHS)),
                expenses.firstPaidOn(organizationId)));
        return new ForecastResponse(today, cash, result.weeks().stream().map(ForecastService::week).toList(),
                lowest(result.weeks(), Week::position), lowest(result.weeks(), Week::positionIfLater),
                CashForecast.LATER_DAYS,
                result.expected().stream().map(e -> new ExpectedInvoiceResponse(e.invoice().id(),
                        e.invoice().number(), e.invoice().customerName(), e.invoice().outstanding().toString(),
                        e.invoice().dueDate(), e.expectedOn(), e.delayDays(), e.basis())).toList(),
                result.overdue().stream().map(i -> new OverdueInvoiceResponse(i.id(), i.number(), i.customerName(),
                        i.outstanding().toString(), i.dueDate())).toList(),
                result.overdue().stream().map(OpenInvoice::outstanding).reduce(Money.ZERO, BigDecimal::add).toString(),
                result.missed().stream().map(m -> new MissedExpense(m.recurringExpenseId(), m.description(),
                        m.amount().toString(), m.dueOn())).toList(),
                result.months(), result.usual().stream()
                        .map(u -> new UsualCategory(u.categoryName(), u.perMonth().toString())).toList());
    }

    private @Nullable StartingCash startingCash(UUID organizationId) {
        var balance = balances.latest(organizationId);
        if (balance == null) {
            return null;
        }
        var received = invoices.receivedAfter(organizationId, balance.balanceOn());
        var paid = expenses.paidAfter(organizationId, balance.balanceOn());
        return new StartingCash(balance.balanceOn(), balance.amount().toString(), received.toString(),
                paid.toString(), balance.amount().add(received).subtract(paid).toString());
    }

    private static @Nullable LowestPosition lowest(List<Week> weeks, Function<Week, @Nullable BigDecimal> position) {
        Week lowest = null;
        for (var week : weeks) {
            var amount = position.apply(week);
            if (amount == null) {
                return null;
            }
            if (lowest == null || amount.compareTo(position.apply(lowest)) < 0) {
                lowest = week;
            }
        }
        var amount = position.apply(lowest);
        return new LowestPosition(lowest.to(), amount.toString(), amount.signum() < 0);
    }

    private static ForecastWeek week(Week week) {
        return new ForecastWeek(week.from(), week.to(), week.incoming().toString(), week.incomingIfLater().toString(),
                week.known().toString(), week.recurring().toString(), week.estimated().toString(),
                week.net().toString(), week.netIfLater().toString(), text(week.position()),
                text(week.positionIfLater()));
    }

    private static @Nullable String text(@Nullable BigDecimal amount) {
        return amount == null ? null : amount.toString();
    }
}
