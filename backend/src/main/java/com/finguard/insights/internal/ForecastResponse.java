package com.finguard.insights.internal;

import com.finguard.insights.internal.CashForecast.DelayBasis;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * {@code cash} and every position are null without a cash balance. {@code usualMonths} is 0 when there are too few
 * complete months to estimate other spending.
 */
record ForecastResponse(LocalDate asOf, @Nullable StartingCash cash, List<ForecastWeek> weeks,
        @Nullable LowestPosition lowest, @Nullable LowestPosition lowestIfLater, int laterDays,
        List<ExpectedInvoiceResponse> expectedInvoices, List<OverdueInvoiceResponse> overdueInvoices,
        String overdueTotal, List<MissedExpense> missedExpenses, int usualMonths, List<UsualCategory> usualSpending) {

    /** {@code now} is the entered balance plus what was received and minus what was paid after its date. */
    record StartingCash(LocalDate balanceOn, String balance, String received, String paid, String now) {
    }

    /** The parts "if later" are for customers who pay {@code laterDays} later than expected. */
    record ForecastWeek(LocalDate from, LocalDate to, String incoming, String incomingIfLater, String knownBills,
            String recurring, String estimated, String net, String netIfLater, @Nullable String position,
            @Nullable String positionIfLater) {
    }

    /** The first week that ends with the least cash. */
    record LowestPosition(LocalDate weekTo, String amount, boolean belowZero) {
    }

    record ExpectedInvoiceResponse(UUID invoiceId, String invoiceNumber, String customerName, String amount,
            LocalDate dueDate, LocalDate expectedOn, int delayDays, DelayBasis basis) {
    }

    record OverdueInvoiceResponse(UUID invoiceId, String invoiceNumber, String customerName, String amount,
            LocalDate dueDate) {
    }

    record MissedExpense(UUID recurringExpenseId, String description, String amount, LocalDate dueOn) {
    }

    record UsualCategory(String categoryName, String perMonth) {
    }
}
