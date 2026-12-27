package com.finguard.reporting.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Money is text, as in the rest of the API. */
final class ReportResponses {

    private ReportResponses() {
    }

    /**
     * {@code moneyIn} and {@code moneyOut} are for the period, by payment date. The other amounts are what is
     * unpaid on {@code asOf}, whatever the period is. The overdue amounts are part of them.
     */
    record SummaryReport(String moneyIn, String moneyOut, String difference, LocalDate asOf, String owedToYou,
            String owedToYouOverdue, String youOwe, String youOweOverdue) {
    }

    record AgingReport(LocalDate asOf, List<CustomerAging> customers, AgingAmounts total) {
    }

    record CustomerAging(UUID customerId, String customerName, AgingAmounts amounts) {
    }

    /** What is still owed, by days since the due date. */
    record AgingAmounts(String notDue, String days1To30, String days31To60, String days61To90, String over90,
            String total) {
    }

    /** By expense date, whether paid or not. Without void expenses. */
    record SpendingReport(List<CategorySpending> categories, String total) {
    }

    record CategorySpending(UUID categoryId, String categoryName, String amount) {
    }

    enum CorrectionType {
        CUSTOMER_PAYMENT, EXPENSE_PAYMENT
    }

    /** {@code recordId} is the payment, or the expense that was reopened. */
    record CorrectionItem(CorrectionType type, UUID recordId, String name, String amount, LocalDate paidOn,
            Instant correctedAt, String reason) {
    }

    record CorrectionPage(List<CorrectionItem> corrections, boolean hasMore) {
    }
}
