package com.finguard.expenses.internal;

import com.finguard.shared.PaymentMethod;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code payments} are newest first. At most one of them is not reversed. */
record ExpenseResponse(UUID id, UUID categoryId, String categoryName, @Nullable UUID vendorId,
        @Nullable String vendorName, String description, String amount, LocalDate expenseDate, LocalDate dueDate,
        ExpenseStatus status, boolean overdue, List<ExpensePaymentResponse> payments,
        @Nullable ExpenseVoid voided, @Nullable ExpenseRecurring recurring, long version) {

    record ExpensePaymentResponse(String amount, LocalDate paidOn, PaymentMethod method, @Nullable String reference,
            @Nullable ExpenseReversal reversal) {
    }

    record ExpenseReversal(Instant reversedAt, String reason) {
    }

    record ExpenseVoid(Instant voidedAt, String reason) {
    }

    /** The recurring expense that this is the bill of, and the first day of the month it is for. */
    record ExpenseRecurring(UUID recurringExpenseId, String description, LocalDate period) {
    }

    record ExpensePage(List<ExpenseResponse> expenses, boolean hasMore) {
    }

    static ExpenseResponse from(Expense e, @Nullable String vendorName, List<ExpensePayment> payments,
            @Nullable ExpenseRecurring recurring, LocalDate today) {
        var status = status(e, payments);
        return new ExpenseResponse(e.getId(), e.getCategory().getId(), e.getCategory().getName(), e.getVendorId(),
                vendorName, e.getDescription(), e.getAmount().toString(), e.getExpenseDate(), e.getDueDate(), status,
                status == ExpenseStatus.UNPAID && e.getDueDate().isBefore(today),
                payments.stream().map(p -> new ExpensePaymentResponse(p.getAmount().toString(), p.getPaidOn(),
                        p.getMethod(), p.getReference(), p.isActive() ? null
                                : new ExpenseReversal(p.getReversedAt(), p.getReversalReason()))).toList(),
                e.getVoidedAt() == null ? null : new ExpenseVoid(e.getVoidedAt(), e.getVoidReason()),
                recurring, e.getVersion());
    }

    static ExpenseStatus status(Expense expense, List<ExpensePayment> payments) {
        if (expense.getVoidedAt() != null) {
            return ExpenseStatus.VOID;
        }
        return payments.stream().anyMatch(ExpensePayment::isActive) ? ExpenseStatus.PAID : ExpenseStatus.UNPAID;
    }
}
