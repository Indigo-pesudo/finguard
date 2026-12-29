package com.finguard.invoicing;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import java.util.ArrayList;
import java.util.UUID;

/** Shortcuts for setting up tax rates and invoices through the real API. */
public final class InvoiceApi {

    private InvoiceApi() {
    }

    public static String taxRatesOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/tax-rates";
    }

    public static String invoicesOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/invoices";
    }

    public static String create(Browser browser, String path, String json) {
        var response = browser.post(path, json);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return response.json("$.id");
    }

    /** A taxable rate from 1 April 2026. */
    public static String taxRate(String name, String percentage) {
        return """
                {"name": "%s", "treatment": "TAXABLE", "percentage": "%s", "effectiveFrom": "2026-04-01",
                 "effectiveTo": null}""".formatted(name, percentage);
    }

    /** Dated 27 December 2026, with Maharashtra as the place of supply. */
    public static String invoice(String customerId, String... lines) {
        return """
                {"customerId": "%s", "invoiceDate": "2026-12-27", "dueDate": "2027-01-26", "placeOfSupply": "27",
                 "lines": [%s]}""".formatted(customerId, String.join(",", lines));
    }

    public static String line(String description, String quantity, String unitPrice, String taxRateId) {
        return line(description, quantity, unitPrice, null, null, taxRateId);
    }

    public static String line(String description, String quantity, String unitPrice, String discountType,
            String discountValue, String taxRateId) {
        return """
                {"description": "%s", "hsnSac": null, "quantity": "%s", "unit": null, "unitPrice": "%s",
                 "discountType": %s, "discountValue": %s, "taxRateId": %s}"""
                .formatted(description, quantity, unitPrice, text(discountType), text(discountValue), text(taxRateId));
    }

    /** Issues the first version of a draft. */
    public static Browser.Response issue(Browser browser, UUID organizationId, String invoiceId, String total) {
        return browser.post(invoicesOf(organizationId) + "/" + invoiceId + "/issue", issueBody(0, total));
    }

    public static String issueBody(int version, String total) {
        return "{\"version\": %d, \"total\": \"%s\"}".formatted(version, total);
    }

    public static String voidBody(int version, String reason) {
        return "{\"version\": %d, \"reason\": \"%s\"}".formatted(version, reason);
    }

    public static String paymentsOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/payments";
    }

    /** Paid on 27 December 2026 by UPI. {@code split} is pairs of invoice and amount. */
    public static String payment(String customerId, String amount, String... split) {
        var allocations = new ArrayList<String>();
        for (int i = 0; i < split.length; i += 2) {
            allocations.add("{\"invoiceId\": \"%s\", \"amount\": \"%s\"}".formatted(split[i], split[i + 1]));
        }
        return """
                {"customerId": "%s", "paidOn": "2026-12-27", "amount": "%s", "method": "UPI", "reference": "R-1",
                 "allocations": [%s]}""".formatted(customerId, amount, String.join(",", allocations));
    }

    /** Paid on 27 December 2026 by bank transfer. {@code split} is groups of invoice, amount and TDS. */
    public static String paymentWithTds(String customerId, String amount, String... split) {
        var allocations = new ArrayList<String>();
        for (int i = 0; i < split.length; i += 3) {
            allocations.add("{\"invoiceId\": \"%s\", \"amount\": \"%s\", \"tds\": %s}"
                    .formatted(split[i], split[i + 1], text(split[i + 2])));
        }
        return """
                {"customerId": "%s", "paidOn": "2026-12-27", "amount": "%s", "method": "BANK_TRANSFER",
                 "reference": null, "allocations": [%s]}""".formatted(customerId, amount, String.join(",", allocations));
    }

    public static String tds(String date, String amount) {
        return "{\"deductedOn\": \"%s\", \"amount\": \"%s\"}".formatted(date, amount);
    }

    /** Dated 28 December 2026. {@code lines} is pairs of line number and amount before tax. */
    public static String credit(String total, Object... lines) {
        var amounts = new ArrayList<String>();
        for (int i = 0; i < lines.length; i += 2) {
            amounts.add("{\"lineNumber\": %s, \"amount\": \"%s\"}".formatted(lines[i], lines[i + 1]));
        }
        return """
                {"creditDate": "2026-12-28", "reason": "Goods returned", "total": %s, "lines": [%s]}"""
                .formatted(text(total), String.join(",", amounts));
    }

    private static String text(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
