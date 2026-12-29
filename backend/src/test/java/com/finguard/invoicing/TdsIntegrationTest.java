package com.finguard.invoicing;

import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.credit;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.issue;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.payment;
import static com.finguard.invoicing.InvoiceApi.paymentWithTds;
import static com.finguard.invoicing.InvoiceApi.paymentsOf;
import static com.finguard.invoicing.InvoiceApi.taxRate;
import static com.finguard.invoicing.InvoiceApi.taxRatesOf;
import static com.finguard.invoicing.InvoiceApi.tds;
import static com.finguard.invoicing.InvoiceApi.voidBody;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.VALID_GSTIN;
import static com.finguard.organization.BusinessApi.details;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** All expected amounts were worked out by hand. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class TdsIntegrationTest {

    private static final String REVERSE = "{\"reason\": \"Mistake\"}";

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String payments;
    private String ravi;
    private String gst18;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = UUID.fromString(create(asha, ORGANIZATIONS, details("Shop", "27", "REGULAR", VALID_GSTIN, "INV")));
        payments = paymentsOf(shop);
        // Large invoices need an address.
        ravi = createContact(asha, shop, customer("Ravi Stores").replace("\"address\": null", "\"address\": \"Pune\""));
        gst18 = create(asha, taxRatesOf(shop), taxRate("GST 18%", "18"));
    }

    // Amounts

    @Test
    void tdsWithAPaymentSettlesTheInvoiceAndIsNotCash() {
        // 1,00,000 + 18% is 1,18,000. The customer keeps 2% of 1,00,000.
        var id = issued("100000", "118000.00");
        assertThat(asha.get(invoicesOf(shop) + "/" + id).<String>json("$.totalBeforeTax")).isEqualTo("100000.00");
        var paid = recorded(payments, paymentWithTds(ravi, "116000", id, "116000", "2000"));
        assertThat(paid.<String>json("$.amount")).isEqualTo("116000.00");
        assertThat(paid.<String>json("$.invoices[0].amount")).isEqualTo("116000.00");
        assertThat(paid.<String>json("$.invoices[0].tds")).isEqualTo("2000.00");
        assertBalance(id, "116000.00", "2000.00", "0.00", "0.00", "PAID");
        assertThat(events().<String>json("$.events[0].changes.paidInvoices.after"))
                .isEqualTo("INV/26-27/0001: ₹116000.00 and ₹2000.00 TDS");
        assertThat(asha.get(deductionsOf(id)).<List<String>>json("$[*].paymentId")).containsExactly(paid.<String>json("$.id"));
        assertThat(asha.get(deductionsOf(id)).<List<String>>json("$[*].deductedOn")).containsExactly("2026-12-27");

        var period = "?from=2026-12-01&to=2026-12-31";
        assertThat(asha.get(ORGANIZATIONS + "/" + shop + "/reports/summary" + period).body())
                .contains("\"116000.00\"").doesNotContain("\"2000.00\"");
    }

    @Test
    void tdsAloneSettlesWhatAnEarlierPaymentLeft() {
        var id = issued("999.99", "1179.99");
        // 10% of 999.99, rounded.
        recorded(payments, payment(ravi, "1079.99", id, "1079.99"));
        assertBalance(id, "1079.99", "0.00", "0.00", "100.00", "PARTLY_PAID");
        var tds = recorded(deductionsOf(id), tds("2026-12-20", "100"));
        assertThat(tds.<String>json("$.amount")).isEqualTo("100.00");
        assertThat(tds.<String>json("$.customerName")).isEqualTo("Ravi Stores");
        assertThat(tds.<String>json("$.invoiceNumber")).isEqualTo("INV/26-27/0001");
        assertThat(tds.<Object>json("$.paymentId")).isNull();
        assertBalance(id, "1079.99", "100.00", "0.00", "0.00", "PAID");
        assertThat(actions()).startsWith("TDS_RECORDED", "PAYMENT_RECORDED");
    }

    @Test
    void onePaymentCanHaveTdsOnSomeOfItsInvoices() {
        var first = issued("1000", "1180.00");
        var second = issued("500", "590.00");
        var paid = recorded(payments, paymentWithTds(ravi, "1650.50", second, "490.50", null, first, "1160", "20.00"));
        assertThat(paid.<List<String>>json("$.invoices[*].tds")).containsOnlyOnce("20.00").hasSize(2);
        assertBalance(first, "1160.00", "20.00", "0.00", "0.00", "PAID");
        assertBalance(second, "490.50", "0.00", "0.00", "99.50", "PARTLY_PAID");
    }

    @Test
    void cashTdsAndCreditTogetherSettleAnInvoice() {
        var id = issued("1000", "1180.00");
        // 100 + 18% is credited. 1180 − 118 − 1000 − 18 − 44 = 0.
        recorded(creditsOf(id), credit("118.00", 1, "100"));
        recorded(payments, paymentWithTds(ravi, "1000", id, "1000", "18"));
        recorded(deductionsOf(id), tds("2026-12-28", "44"));
        assertBalance(id, "1000.00", "62.00", "118.00", "0.00", "PAID");
        assertFieldError(asha.post(deductionsOf(id), tds("2026-12-28", "0.01")), "amount");
    }

    @Test
    void refusesWrongAmountsDatesAndInvoices() {
        var id = issued("100", "118.00");
        assertFieldError(asha.post(payments, paymentWithTds(ravi, "110", id, "110", "8.01")), "allocations[0].tds");
        assertFieldError(asha.post(payments, paymentWithTds(ravi, "110", id, "110", "-1")), "allocations[0].tds");
        assertFieldError(asha.post(payments, paymentWithTds(ravi, "110", id, "110", "1.001")), "allocations[0].tds");
        // The amount received must be the cash alone.
        assertFieldError(asha.post(payments, paymentWithTds(ravi, "118", id, "116", "2")), "amount");
        assertFieldError(asha.post(deductionsOf(id), tds("2026-12-28", "118.01")), "amount");
        assertFieldError(asha.post(deductionsOf(id), tds("2026-12-28", "0")), "amount");
        assertFieldError(asha.post(deductionsOf(id), tds("2026-12-28", " ")), "amount");
        assertFieldError(asha.post(deductionsOf(id), tds("2099-01-01", "1")), "deductedOn");
        var draft = create(asha, invoicesOf(shop), invoice(ravi, line("Paper", "1", "100", gst18)));
        assertCode(asha.post(deductionsOf(draft), tds("2026-12-28", "1")), "INVOICE_NOT_ISSUED");
        assertThat(count("payments") + count("tds_deductions")).isZero();
        assertThat(asha.get(invoicesOf(shop) + "/" + id).<Integer>json("$.version")).isEqualTo(1);
        // A TDS of 0 is the same as none.
        recorded(payments, paymentWithTds(ravi, "118", id, "118", "0"));
        assertThat(count("tds_deductions")).isZero();
    }

    // Reversing

    @Test
    void reversingAPaymentReversesOnlyItsOwnTds() {
        var id = issued("1000", "1180.00");
        recorded(deductionsOf(id), tds("2026-12-20", "5"));
        var paid = recorded(payments, paymentWithTds(ravi, "1160", id, "1160", "15")).<String>json("$.id");
        assertBalance(id, "1160.00", "20.00", "0.00", "0.00", "PAID");
        var ofPayment = jdbc.queryForObject("SELECT id FROM tds_deductions WHERE payment_id IS NOT NULL", UUID.class);
        assertCode(asha.post(reversalOf(ofPayment.toString()), REVERSE), "TDS_BELONGS_TO_PAYMENT");

        var reversed = asha.post(payments + "/" + paid + "/reverse", "{\"reason\": \"Bounced\"}");
        assertThat(reversed.status()).as(reversed.body()).isEqualTo(200);
        assertThat(reversed.<String>json("$.invoices[0].tds")).isEqualTo("15.00");
        assertBalance(id, "0.00", "5.00", "0.00", "1175.00", "PARTLY_PAID");
        assertThat(asha.get(deductionsOf(id)).<List<String>>json("$[?(@.reversal)].reversal.reason"))
                .containsExactly("Bounced");
    }

    @Test
    void reversingTdsKeepsItAndTheInvoiceIsOwedAgain() {
        var id = issued("1000", "1180.00");
        var tds = recorded(deductionsOf(id), tds("2026-12-20", "20")).<String>json("$.id");
        assertCode(asha.post(invoicesOf(shop) + "/" + id + "/void", voidBody(1, "Mistake")), "INVOICE_HAS_TDS");
        assertThat(asha.post(reversalOf(tds), "{\"reason\": \" \"}").status()).isEqualTo(400);
        var reversed = asha.post(reversalOf(tds), REVERSE);
        assertThat(reversed.status()).as(reversed.body()).isEqualTo(200);
        assertThat(reversed.<String>json("$.reversal.reason")).isEqualTo("Mistake");
        assertBalance(id, "0.00", "0.00", "0.00", "1180.00", "UNPAID");
        assertCode(asha.post(reversalOf(tds), REVERSE), "TDS_ALREADY_REVERSED");
        assertThat(asha.get(deductionsOf(id)).<List<String>>json("$[*].id")).containsExactly(tds);
        assertThat(actions()).startsWith("TDS_REVERSED", "TDS_RECORDED");
        assertThat(asha.post(invoicesOf(shop) + "/" + id + "/void", voidBody(1, "Mistake")).status()).isEqualTo(200);
    }

    // Lists

    @Test
    void totalsOfAFinancialYearLeaveOutReversedTds() {
        var meera = createContact(asha, shop, customer("Meera"));
        var id = issued("1000", "1180.00");
        var other = issuedTo(meera, "1000", "1180.00");
        recorded(deductionsOf(id), tds("2026-03-31", "1"));
        recorded(deductionsOf(id), tds("2026-04-01", "2"));
        recorded(deductionsOf(id), tds("2026-12-28", "3.50"));
        recorded(deductionsOf(other), tds("2026-12-27", "10"));
        var wrong = recorded(deductionsOf(other), tds("2026-12-26", "100")).<String>json("$.id");
        asha.post(reversalOf(wrong), REVERSE);

        var year = asha.get(yearOf(2026));
        assertThat(year.<String>json("$.from")).isEqualTo("2026-04-01");
        assertThat(year.<String>json("$.to")).isEqualTo("2027-03-31");
        assertThat(year.<String>json("$.total")).isEqualTo("15.50");
        assertThat(year.<List<String>>json("$.customers[*].customerName")).containsExactly("Meera", "Ravi Stores");
        assertThat(year.<List<String>>json("$.customers[*].total")).containsExactly("10.00", "5.50");
        assertThat(year.<List<String>>json("$.deductions[*].amount"))
                .containsExactly("3.50", "10.00", "100.00", "2.00");
        assertThat(asha.get(yearOf(2025)).<String>json("$.total")).isEqualTo("1.00");
        assertThat(asha.get(yearOf(2024)).<String>json("$.total")).isEqualTo("0.00");
        assertThat(asha.get(yearOf(1)).status()).isEqualTo(400);
    }

    @Test
    void filtersAndReportsFollowTheBalance() {
        var part = issued("100", "118.00");
        var whole = issued("100", "118.00");
        recorded(deductionsOf(part), tds("2026-12-28", "18"));
        recorded(payments, paymentWithTds(ravi, "116", whole, "116", "2"));
        assertThat(ids("PARTLY_PAID")).containsExactly(part);
        assertThat(ids("OUTSTANDING")).containsExactly(part);
        assertThat(ids("UNPAID")).isEmpty();
        assertThat(ids("PAID")).containsExactly(whole);
        assertThat(ids("CREDITED")).isEmpty();
        var base = ORGANIZATIONS + "/" + shop;
        assertThat(asha.get(base + "/reports/receivables-aging").body()).contains("\"100.00\"")
                .doesNotContain("118.00");
        assertThat(asha.get(base + "/forecast").<List<String>>json("$.expectedInvoices[*].amount"))
                .containsExactly("100.00");
    }

    // Sent twice or at once

    @Test
    void sendingTheSameFormManyTimesAtOnceRecordsTdsOnce() throws Exception {
        var id = issued("1000", "1180.00");
        var key = UUID.randomUUID().toString();
        var alone = atOnce(IntStream.range(0, 8).<Callable<Browser.Response>>mapToObj(
                i -> () -> asha.postWithKey(deductionsOf(id), tds("2026-12-28", "20"), key)).toList());
        assertThat(alone).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertThat(alone.stream().map(Browser.Response::body).distinct()).hasSize(1);
        assertThat(asha.postWithKey(deductionsOf(id), tds("2026-12-28", "20.00"), key).status()).isEqualTo(201);
        assertCode(asha.postWithKey(deductionsOf(id), tds("2026-12-28", "21"), key), "IDEMPOTENCY_KEY_USED");
        assertCode(asha.postWithKey(deductionsOf(issued("1000", "1180.00")), tds("2026-12-28", "20"), key),
                "IDEMPOTENCY_KEY_USED");

        var paid = atOnce(IntStream.range(0, 8).<Callable<Browser.Response>>mapToObj(
                i -> () -> asha.postWithKey(payments, paymentWithTds(ravi, "500", id, "500", "10"), key)).toList());
        assertThat(paid.stream().map(Browser.Response::body).distinct()).hasSize(1);
        // Different TDS is a different payment.
        assertCode(asha.postWithKey(payments, paymentWithTds(ravi, "500", id, "500", "11"), key),
                "IDEMPOTENCY_KEY_USED");
        assertCode(asha.postWithKey(payments, paymentWithTds(ravi, "500", id, "500", null), key),
                "IDEMPOTENCY_KEY_USED");
        assertBalance(id, "500.00", "30.00", "0.00", "650.00", "PARTLY_PAID");
        assertThat(count("tds_deductions")).isEqualTo(2);
    }

    @Test
    void cashTdsAndCreditsAtOnceNeverExceedTheInvoice() throws Exception {
        for (int round = 0; round < 4; round++) {
            var id = issued("100", "118.00");
            var results = atOnce(IntStream.range(0, 9).<Callable<Browser.Response>>mapToObj(i -> () -> switch (i % 3) {
                case 0 -> asha.post(deductionsOf(id), tds("2026-12-28", "35.40"));
                case 1 -> asha.post(creditsOf(id), credit("35.40", 1, "30"));
                default -> asha.post(payments, paymentWithTds(ravi, "30", id, "30", "5.40"));
            }).toList());
            // Each takes 35.40. Three are 106.20, and a fourth would be more than 118.
            assertThat(results.stream().filter(r -> r.status() == 201)).hasSize(3);
            assertThat(results.stream().filter(r -> r.status() == 400)).hasSize(6);
            assertThat(asha.get(invoicesOf(shop) + "/" + id).<String>json("$.balance.outstanding")).isEqualTo("11.80");
        }
    }

    @Test
    void tdsAndAVoidOfTheInvoiceAtOnceNeverBothSucceed() throws Exception {
        for (int round = 0; round < 6; round++) {
            var id = issued("100", "118.00");
            var results = atOnce(List.of(() -> asha.post(deductionsOf(id), tds("2026-12-28", "2")),
                    () -> asha.post(invoicesOf(shop) + "/" + id + "/void", voidBody(1, "Mistake"))));
            assertThat(results.stream().filter(r -> r.status() < 300)).hasSize(1);
        }
    }

    @Test
    void onlyOneOfManySimultaneousReversalsWins() throws Exception {
        var id = issued("100", "118.00");
        var path = reversalOf(recorded(deductionsOf(id), tds("2026-12-28", "2")).json("$.id"));
        var results = atOnce(IntStream.range(0, 6).<Callable<Browser.Response>>mapToObj(
                i -> () -> asha.post(path, REVERSE)).toList());
        assertThat(results.stream().map(Browser.Response::status).sorted())
                .containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(actions()).filteredOn("TDS_REVERSED"::equals).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TDS_RECORDED", "TDS_REVERSED", "PAYMENT_RECORDED", "PAYMENT_REVERSED"})
    void nothingIsSavedWhenTheActivityLogFails(String action) throws SQLException {
        var id = issued("1000", "1180.00");
        var tds = recorded(deductionsOf(id), tds("2026-12-28", "2")).<String>json("$.id");
        var paid = recorded(payments, paymentWithTds(ravi, "100", id, "100", "3")).<String>json("$.id");
        TestDatabase.execute(postgres, "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> '" + action
                + "') NOT VALID");
        try {
            var response = switch (action) {
                case "TDS_RECORDED" -> asha.post(deductionsOf(id), tds("2026-12-28", "2"));
                case "TDS_REVERSED" -> asha.post(reversalOf(tds), REVERSE);
                case "PAYMENT_RECORDED" -> asha.post(payments, paymentWithTds(ravi, "100", id, "100", "3"));
                default -> asha.post(payments + "/" + paid + "/reverse", REVERSE);
            };
            assertThat(response.status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertBalance(id, "100.00", "5.00", "0.00", "1075.00", "PARTLY_PAID");
    }

    // Database rules

    @Test
    void theDatabaseRefusesAnyChangeAndWrongLinks() {
        var id = issued("1000", "1180.00");
        var tds = UUID.fromString(recorded(deductionsOf(id), tds("2026-12-28", "2")).json("$.id"));
        recorded(payments, paymentWithTds(ravi, "100", id, "100", "3"));
        assertRefused("TDS deductions are permanent", "UPDATE tds_deductions SET deducted_on = '2026-12-01'");
        assertRefused("TDS deductions are permanent", """
                UPDATE tds_deductions SET deducted_on = '2026-12-01', reversed_at = now(), reversed_by = recorded_by,
                    reversal_reason = 'x'""");
        assertRefused("permission denied", "DELETE FROM tds_deductions");
        assertRefused("permission denied", "DELETE FROM settlement_adjustments");
        assertRefused("permission denied", "UPDATE settlement_adjustments SET amount = 1");
        jdbc.update("""
                UPDATE tds_deductions SET reversed_at = now(), reversed_by = recorded_by, reversal_reason = 'x'
                WHERE id = ?""", tds);
        assertRefused("TDS deductions are permanent", """
                UPDATE tds_deductions SET reversed_at = NULL, reversed_by = NULL, reversal_reason = NULL
                WHERE id = ?""", tds);

        var copy = """
                INSERT INTO tds_deductions SELECT (jsonb_populate_record(t, jsonb_build_object('id', gen_random_uuid(),
                    'idempotency_key', gen_random_uuid()) || ?::jsonb)).* FROM tds_deductions t WHERE id = ?""";
        var meera = createContact(asha, shop, customer("Meera"));
        var other = issued("1000", "1180.00");
        var paymentId = jdbc.queryForObject("SELECT id FROM payments", UUID.class);
        assertRefused("does not settle its invoice", copy, "{}", tds);
        assertRefused("fk_tds_deductions_invoice", copy, "{\"customer_id\": \"" + meera + "\"}", tds);
        assertRefused("fk_tds_deductions_invoice", copy, "{\"organization_id\": \"" + meera + "\"}", tds);
        assertRefused("ck_tds_deductions_source", copy, "{\"payment_id\": \"" + paymentId + "\"}", tds);
        assertRefused("ck_tds_deductions_source", copy, "{\"request_hash\": null}", tds);
        assertRefused("ck_tds_deductions_amount", copy, "{\"amount\": 0}", tds);
        // The payment did not pay this invoice.
        assertRefused("fk_tds_deductions_allocation", copy, "{\"payment_id\": \"" + paymentId + "\", \"invoice_id\": \""
                + other + "\", \"idempotency_key\": null, \"request_hash\": null}", tds);
        var settle = """
                INSERT INTO settlement_adjustments (id, organization_id, customer_id, invoice_id, kind,
                    tds_deduction_id, amount)
                SELECT gen_random_uuid(), organization_id, customer_id, invoice_id, ?, %s, ? FROM tds_deductions
                WHERE id = ?""";
        assertRefused("uq_settlement_adjustments_tds_deduction", settle.formatted("id"), "TDS", 2, tds);
        assertRefused("ck_settlement_adjustments_kind", settle.formatted("id"), "CREDIT_NOTE", 2, tds);
        assertRefused("ck_settlement_adjustments_kind", settle.formatted("NULL"), "TDS", 2, tds);
        assertRefused("fk_settlement_adjustments_tds_deduction", settle.formatted("gen_random_uuid()"), "TDS", 2, tds);
    }

    private String deductionsOf(String invoiceId) {
        return invoicesOf(shop) + "/" + invoiceId + "/tds-deductions";
    }

    private String creditsOf(String invoiceId) {
        return invoicesOf(shop) + "/" + invoiceId + "/credit-notes";
    }

    private String reversalOf(String deductionId) {
        return ORGANIZATIONS + "/" + shop + "/tds-deductions/" + deductionId + "/reverse";
    }

    private String yearOf(int year) {
        return ORGANIZATIONS + "/" + shop + "/tds-deductions?financialYear=" + year;
    }

    private String issued(String price, String total) {
        return issuedTo(ravi, price, total);
    }

    private String issuedTo(String customerId, String price, String total) {
        var id = create(asha, invoicesOf(shop), invoice(customerId, line("Work", "1", price, gst18)));
        var response = issue(asha, shop, id, total);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return id;
    }

    private Browser.Response recorded(String path, String json) {
        var response = asha.post(path, json);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return response;
    }

    private void assertBalance(String invoiceId, String received, String deducted, String credited, String outstanding,
            String status) {
        var invoice = asha.get(invoicesOf(shop) + "/" + invoiceId);
        assertThat(invoice.<Map<String, Object>>json("$.balance"))
                .containsEntry("received", received).containsEntry("deducted", deducted)
                .containsEntry("credited", credited).containsEntry("outstanding", outstanding)
                .containsEntry("status", status);
        // No screen may show an invoice whose parts do not add up.
        assertThat(Stream.of(received, deducted, credited, outstanding).map(BigDecimal::new)
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(invoice.<String>json("$.total"));
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }

    private static void assertCode(Browser.Response response, String code) {
        assertThat(response.status()).as(response.body()).isEqualTo(409);
        assertThat(response.<String>json("$.code")).isEqualTo(code);
    }

    private void assertRefused(String message, String sql, Object... arguments) {
        assertThatThrownBy(() -> jdbc.update(sql, arguments)).as(sql).hasStackTraceContaining(message);
    }

    private static List<Browser.Response> atOnce(List<Callable<Browser.Response>> tasks) throws Exception {
        try (var pool = Executors.newFixedThreadPool(tasks.size())) {
            return pool.invokeAll(tasks).stream().map(f -> f.resultNow()).toList();
        }
    }

    private List<String> ids(String status) {
        return asha.get(invoicesOf(shop) + "?status=" + status).json("$.invoices[*].id");
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private Browser.Response events() {
        return asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
    }

    private List<String> actions() {
        return events().json("$.events[*].action");
    }
}
