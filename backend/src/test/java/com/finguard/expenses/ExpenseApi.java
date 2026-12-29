package com.finguard.expenses;

import com.finguard.Browser;
import java.util.List;
import java.util.UUID;

/** Shortcuts for setting up expenses through the real API. */
public final class ExpenseApi {

    private ExpenseApi() {
    }

    public static String expensesOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/expenses";
    }

    public static String categoriesOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/expense-categories";
    }

    /** One of the categories that every business starts with. */
    public static String categoryId(Browser browser, UUID organizationId, String name) {
        return browser.get(categoriesOf(organizationId)).<List<String>>json("$[?(@.name == '" + name + "')].id")
                .getFirst();
    }

    /** Dated 1 December 2026, due on 15 December, without a vendor. {@code payment} is null when unpaid. */
    public static String expense(String categoryId, String description, String amount, String payment) {
        return """
                {"categoryId": "%s", "vendorId": null, "description": "%s", "amount": "%s",
                 "expenseDate": "2026-12-01", "dueDate": "2026-12-15", "payment": %s}"""
                .formatted(categoryId, description, amount, payment);
    }

    public static String budgetsOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/budgets";
    }

    /** Null as the amount means no limit. */
    public static String budget(String month, String amount) {
        return "{\"month\": \"%s\", \"amount\": %s}".formatted(month, amount == null ? "null" : "\"" + amount + "\"");
    }

    public static String recurringOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/recurring-expenses";
    }

    /** Without a vendor or an end. */
    public static String recurring(String categoryId, String description, String amount, String frequency,
            String firstDueOn) {
        return """
                {"categoryId": "%s", "vendorId": null, "description": "%s", "amount": "%s", "frequency": "%s",
                 "firstDueOn": "%s", "endsOn": null}"""
                .formatted(categoryId, description, amount, frequency, firstDueOn);
    }

    /** Null as the period means the month in which the expense is due. */
    public static String link(String recurringExpenseId, String period) {
        return "{\"recurring\": {\"recurringExpenseId\": \"%s\", \"period\": %s}}"
                .formatted(recurringExpenseId, period == null ? "null" : "\"" + period + "\"");
    }

    public static String paidOn(String date) {
        return "{\"paidOn\": \"%s\", \"method\": \"UPI\", \"reference\": \"R-1\"}".formatted(date);
    }

    public static String markPaid(int version, String date) {
        return "{\"version\": %d, \"payment\": %s}".formatted(version, paidOn(date));
    }

    public static String correction(int version, String reason) {
        return "{\"version\": %d, \"reason\": \"%s\"}".formatted(version, reason);
    }
}
