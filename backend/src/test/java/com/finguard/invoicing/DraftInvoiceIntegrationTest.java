package com.finguard.invoicing;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.taxRate;
import static com.finguard.invoicing.InvoiceApi.taxRatesOf;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.VALID_GSTIN;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.details;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DraftInvoiceIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String invoices;
    private String ravi;
    private String gst18;

    /** A regular business in Maharashtra. */
    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = UUID.fromString(create(asha, ORGANIZATIONS, details("Asha Traders", "27", "REGULAR", VALID_GSTIN, "INV")));
        invoices = invoicesOf(shop);
        ravi = createContact(asha, shop, customer("Ravi Stores"));
        gst18 = create(asha, taxRatesOf(shop), taxRate("GST 18%", "18"));
    }

    // Tax rates

    @Test
    void aRateIsListedUntilRetiredAndThenRefusedOnInvoices() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18)));

        assertThat(asha.post(taxRatesOf(shop) + "/" + gst18 + "/retire", "").<Boolean>json("$.retired")).isTrue();
        assertThat(asha.post(taxRatesOf(shop) + "/" + gst18 + "/retire", "").status()).isEqualTo(200);

        assertFieldError(asha.post(invoices, invoice(ravi, line("Paper", "1", "100", gst18))), "lines[0].taxRateId");
        assertThat(asha.get(invoices + "/" + id).<String>json("$.total")).isEqualTo("118.00");
        assertThat(actions()).startsWith("TAX_RATE_RETIRED", "INVOICE_DRAFT_CREATED", "TAX_RATE_CREATED");
        assertThat(actions()).filteredOn("TAX_RATE_RETIRED"::equals).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "' ',  TAXABLE,   18,     2026-04-01, null,       name",
            "GST,  TAXABLE,   null,   2026-04-01, null,       percentage",
            "GST,  TAXABLE,   0,      2026-04-01, null,       percentage",
            "GST,  TAXABLE,   100.01, 2026-04-01, null,       percentage",
            "GST,  TAXABLE,   1.125,  2026-04-01, null,       percentage",
            "GST,  TAXABLE,   1e1,    2026-04-01, null,       percentage",
            "GST,  EXEMPT,    5,      2026-04-01, null,       percentage",
            "GST,  TAXABLE,   18,     null,       null,       effectiveFrom",
            "GST,  TAXABLE,   18,     0206-04-01, null,       effectiveFrom",
            "GST,  TAXABLE,   18,     2026-04-01, 2026-03-31, effectiveTo"})
    void rejectsWrongRatesBesideTheField(String name, String treatment, String percentage, String from, String to,
            String field) {
        var body = """
                {"name": "%s", "treatment": "%s", "percentage": %s, "effectiveFrom": %s, "effectiveTo": %s}"""
                .formatted(name, treatment, quoted(percentage), quoted(from), quoted(to));
        assertFieldError(asha.post(taxRatesOf(shop), body), field);
    }

    @Test
    void aRateAppliesOnItsFirstAndLastDayOnly() {
        var december = create(asha, taxRatesOf(shop), """
                {"name": "December", "treatment": "TAXABLE", "percentage": "5", "effectiveFrom": "2026-12-01",
                 "effectiveTo": "2026-12-31"}""");
        var body = invoice(ravi, line("Paper", "1", "100", december));
        assertFieldError(asha.post(invoices, body.replace("2026-12-27", "2026-11-30")), "lines[0].taxRateId");
        assertThat(asha.post(invoices, body.replace("2026-12-27", "2026-12-01")).status()).isEqualTo(201);
        assertThat(asha.post(invoices, body.replace("2026-12-27", "2026-12-31")).status()).isEqualTo(201);
        assertFieldError(asha.post(invoices, body.replace("2026-12-27", "2027-01-01")), "lines[0].taxRateId");
    }

    // Amounts

    @Test
    void calculatesAndKeepsTheWorkedExample() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "3", "333.33", "PERCENTAGE", "10", gst18)));

        var saved = asha.get(invoices + "/" + id);
        assertThat(saved.<Map<String, Object>>json("$"))
                .containsEntry("status", "DRAFT").containsEntry("customerName", "Ravi Stores")
                .containsEntry("supplyType", "INTRA_STATE").containsEntry("grossTotal", "999.99")
                .containsEntry("discountTotal", "100.00").containsEntry("taxableTotal", "899.99")
                .containsEntry("roundOffAmount", "0.00").containsEntry("total", "1061.99").containsEntry("version", 0);
        assertThat(saved.<List<Map<String, String>>>json("$.taxTotals")).containsExactly(
                Map.of("taxType", "CGST", "amount", "81.00"), Map.of("taxType", "SGST", "amount", "81.00"));
        assertThat(saved.<Map<String, Object>>json("$.lines[0]"))
                .containsEntry("quantity", "3").containsEntry("unitPrice", "333.33").containsEntry("discountValue", "10")
                .containsEntry("taxRateName", "GST 18%").containsEntry("total", "1061.99");
    }

    @Test
    void placeOfSupplyDecidesTheTaxNotTheCustomersState() {
        var response = asha.post(invoices, invoice(ravi, line("Paper", "1", "100", gst18))
                .replace("\"placeOfSupply\": \"27\"", "\"placeOfSupply\": \"29\""));
        assertThat(response.<String>json("$.supplyType")).isEqualTo("INTER_STATE");
        assertThat(response.<List<String>>json("$.taxTotals[*].taxType")).containsExactly("IGST");
        assertThat(response.<String>json("$.total")).isEqualTo("118.00");
    }

    @Test
    void theRoundOffSettingOfTheBusinessIsUsed() {
        var settings = details("Asha Traders", "27", "REGULAR", VALID_GSTIN, "INV")
                .replace("\"roundOffEnabled\": false", "\"roundOffEnabled\": true");
        assertThat(asha.put(ORGANIZATIONS + "/" + shop + "?version=0", settings).status()).isEqualTo(200);

        var response = asha.post(invoices, invoice(ravi, line("Paper", "3", "333.33", "PERCENTAGE", "10", gst18)));

        assertThat(response.<String>json("$.roundOffAmount")).isEqualTo("0.01");
        assertThat(response.<String>json("$.total")).isEqualTo("1062.00");
    }

    @Test
    void exemptAndNilRatedLinesHaveNoTax() {
        var lines = new ArrayList<String>();
        for (var treatment : List.of("EXEMPT", "NIL_RATED")) {
            var rate = create(asha, taxRatesOf(shop), """
                    {"name": "%s", "treatment": "%s", "percentage": null, "effectiveFrom": "2026-04-01",
                     "effectiveTo": null}""".formatted(treatment, treatment));
            lines.add(line("Item", "1", "50", rate));
        }
        var response = asha.post(invoices, invoice(ravi, lines.toArray(String[]::new)));
        assertThat(response.<String>json("$.total")).isEqualTo("100.00");
        assertThat(response.<List<Object>>json("$.taxTotals")).isEmpty();
        assertThat(response.<List<String>>json("$.lines[*].taxTreatment")).containsExactly("EXEMPT", "NIL_RATED");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"UNREGISTERED, null", "COMPOSITION, 27AAPFU0939F1ZV"})
    void businessesThatCannotChargeGstAddNone(String status, String gstin) {
        var other = UUID.fromString(create(asha, ORGANIZATIONS, details("Other", "27", status, gstin, "INV")));
        var customer = createContact(asha, other, customer("Meera"));
        var rate = create(asha, taxRatesOf(other), taxRate("GST 18%", "18"));

        assertFieldError(asha.post(invoicesOf(other), invoice(customer, line("Paper", "1", "100", rate))),
                "lines[0].taxRateId");
        var response = asha.post(invoicesOf(other), invoice(customer, line("Paper", "1", "100", null)));
        assertThat(response.<String>json("$.total")).isEqualTo("100.00");
        assertThat(response.<String>json("$.supplyType")).isNull();
        assertThat(response.<List<Object>>json("$.taxTotals")).isEmpty();
    }

    // Wrong input

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "' ',   1,      100,     null,       null,   lines[0].description",
            "Paper, 0,      100,     null,       null,   lines[0].quantity",
            "Paper, 0.0001, 100,     null,       null,   lines[0].quantity",
            "Paper, -1,     100,     null,       null,   lines[0].quantity",
            "Paper, 1e3,    100,     null,       null,   lines[0].quantity",
            "Paper, 1,      -5,      null,       null,   lines[0].unitPrice",
            "Paper, 1,      '1,000', null,       null,   lines[0].unitPrice",
            "Paper, 1,      1.00001, null,       null,   lines[0].unitPrice",
            "Paper, 1,      100,     AMOUNT,     100.01, lines[0].discountValue",
            "Paper, 1,      100,     PERCENTAGE, 100.01, lines[0].discountValue",
            "Paper, 1,      100,     PERCENTAGE, null,   lines[0].discountValue",
            "Paper, 1,      100,     null,       5,      lines[0].discountType",
            "Paper, 999999999, 9999999999, null, null,   lines[0].unitPrice"})
    void rejectsWrongLinesBesideTheField(String description, String quantity, String price, String discountType,
            String discount, String field) {
        var good = line("Good", "1", "1", gst18);
        var bad = line(description, quantity, price, discountType, discount, gst18);
        assertFieldError(asha.post(invoices, invoice(ravi, bad)), field);
        assertFieldError(asha.post(invoices, invoice(ravi, good, bad)), field.replace("0", "1"));
        assertThat(asha.get(invoices).<List<Object>>json("$.invoices")).isEmpty();
    }

    @Test
    void rejectsWrongHeadersBesideTheField() {
        var good = invoice(ravi, line("Paper", "1", "100", gst18));
        assertFieldError(asha.post(invoices, good.replace("2027-01-26", "2026-12-26")), "dueDate");
        assertFieldError(asha.post(invoices, good.replace("\"placeOfSupply\": \"27\"", "\"placeOfSupply\": \"99\"")),
                "placeOfSupply");
        assertFieldError(asha.post(invoices, invoice(ravi)), "lines");
        assertFieldError(asha.post(invoices, invoice(ravi, "null")), "lines[0]");
        assertFieldError(asha.post(invoices, invoice(ravi, line("Paper", "1", "100", null))), "lines[0].taxRateId");
        var tooMany = IntStream.range(0, 101).mapToObj(i -> line("Paper", "1", "1", gst18)).toArray(String[]::new);
        assertFieldError(asha.post(invoices, invoice(ravi, tooMany)), "lines");
        var tooLarge = line("Paper", "1", "9999999999", gst18).replace("\"quantity\": \"1\"", "\"quantity\": \"99\"");
        assertFieldError(asha.post(invoices, invoice(ravi, tooLarge, tooLarge)), "lines");
    }

    @Test
    void theCustomerMustBeAnActiveCustomerOfThisBusiness() {
        var paper = line("Paper", "1", "100", gst18);
        var vendor = createContact(asha, shop, contact("Vendor", false, true, "27", null));
        var other = createBusiness(asha, "Other");
        var otherCustomer = createContact(asha, other, customer("Elsewhere"));
        var archived = createContact(asha, shop, customer("Archived"));
        asha.post(contactsOf(shop) + "/" + archived + "/archive", "");

        for (var id : List.of(vendor, otherCustomer, archived, UUID.randomUUID().toString())) {
            assertFieldError(asha.post(invoices, invoice(id, paper)), "customerId");
        }
    }

    @Test
    void aTaxRateOfAnotherBusinessIsRefused() {
        var other = createBusiness(asha, "Other");
        var otherRate = create(asha, taxRatesOf(other), taxRate("GST 5%", "5"));
        assertFieldError(asha.post(invoices, invoice(ravi, line("Paper", "1", "100", otherRate))),
                "lines[0].taxRateId");
    }

    // Editing and deleting

    @Test
    void savingReplacesTheLinesAndRaisesTheVersion() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18), line("Pens", "2", "10", gst18)));
        var one = invoices + "/" + id;

        var saved = asha.put(one + "?version=0", invoice(ravi, line("Pens", "2", "10", gst18),
                line("Ink", "1", "50", gst18), line("Paper", "1", "100", gst18)));

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        assertThat(saved.<Integer>json("$.version")).isEqualTo(1);
        assertThat(asha.get(one).<List<String>>json("$.lines[*].description")).containsExactly("Pens", "Ink", "Paper");
        assertThat(asha.get(one).<String>json("$.total")).isEqualTo("200.60");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_lines", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_line_taxes", Integer.class)).isEqualTo(6);
    }

    @Test
    void changingOnlyALineStillBlocksAnOlderEdit() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18)));
        var one = invoices + "/" + id + "?version=0";
        assertThat(asha.put(one, invoice(ravi, line("Card", "1", "100", gst18))).status()).isEqualTo(200);

        var late = asha.put(one, invoice(ravi, line("Lost", "1", "100", gst18)));
        assertThat(late.status()).isEqualTo(409);
        assertThat(asha.delete(one).status()).isEqualTo(409);
        assertThat(asha.get(invoices + "/" + id).<String>json("$.lines[0].description")).isEqualTo("Card");
    }

    @Test
    void onlyOneOfManySimultaneousChangesWins() throws Exception {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18)));
        try (var pool = Executors.newFixedThreadPool(8)) {
            var changes = IntStream.range(0, 8).<Callable<Integer>>mapToObj(i -> () ->
                    asha.put(invoices + "/" + id + "?version=0", invoice(ravi, line("Edit " + i, "1", "1", gst18)))
                            .status()).toList();
            assertThat(pool.invokeAll(changes).stream().map(f -> f.resultNow()).sorted())
                    .containsExactly(200, 409, 409, 409, 409, 409, 409, 409);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_lines", Integer.class)).isEqualTo(1);
    }

    @Test
    void aDeletedDraftIsGoneButItsHistoryStays() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18)));
        assertThat(asha.delete(invoices + "/" + id + "?version=0").status()).isEqualTo(204);

        assertThat(asha.get(invoices + "/" + id).status()).isEqualTo(404);
        assertThat(asha.get(invoices).<List<Object>>json("$.invoices")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_line_taxes", Integer.class)).isZero();
        assertThat(actions()).startsWith("INVOICE_DRAFT_DELETED");
        assertThat(events().<String>json("$.events[0].changes.total.before")).isEqualTo("118.00");
    }

    @Test
    void theActivityLogShowsWhatChangedInReadableLines() {
        var id = create(asha, invoices, invoice(ravi, line("Paper", "2", "50.50", "AMOUNT", "1", gst18)));
        assertThat(events().<String>json("$.events[0].changes.lines.after"))
                .isEqualTo("Paper: 2 × ₹50.5, discount ₹1.00, GST 18% = ₹118.00");

        asha.put(invoices + "/" + id + "?version=0", invoice(ravi, line("Paper", "2", "50.50", "AMOUNT", "1", gst18)));
        assertThat(actions()).startsWith("INVOICE_DRAFT_CREATED");
        asha.put(invoices + "/" + id + "?version=1",
                invoice(ravi, line("Paper", "2", "50.50", "AMOUNT", "1", gst18)).replace("2027-01-26", "2027-01-31"));
        assertThat(events().<Map<String, Object>>json("$.events[0].changes")).containsOnlyKeys("customerName", "dueDate");
    }

    @Test
    void theListIsNewestFirstInPages() {
        for (int i = 1; i <= 51; i++) {
            create(asha, invoices, invoice(ravi, line("Paper", "1", String.valueOf(i), gst18)));
        }
        assertThat(asha.get(invoices).<List<String>>json("$.invoices[*].total")).hasSize(50).startsWith("60.18");
        assertThat(asha.get(invoices).<Boolean>json("$.hasMore")).isTrue();
        assertThat(asha.get(invoices + "?page=1").<List<String>>json("$.invoices[*].total")).containsExactly("1.18");
    }

    // Database rules

    @Test
    void theDatabaseRefusesWrongArithmeticAndLinksToAnotherBusiness() {
        var id = UUID.fromString(create(asha, invoices, invoice(ravi, line("Paper", "1", "100", gst18))));
        var other = createBusiness(asha, "Other");
        var elsewhere = UUID.fromString(createContact(asha, other, customer("Elsewhere")));

        assertRefused("ck_invoices_total", "UPDATE invoices SET total = 117.99 WHERE id = ?", id);
        assertRefused("ck_invoice_line_taxes_amount", "UPDATE invoice_line_taxes SET tax_amount = 8.99 WHERE percentage = ?",
                new BigDecimal("9"));
        assertRefused("ck_invoice_lines_total", "UPDATE invoice_lines SET total = 1 WHERE invoice_id = ?", id);
        assertRefused("fk_invoices_customer", "UPDATE invoices SET customer_id = ? WHERE id = ?", elsewhere, id);
        var otherInvoice = UUID.fromString(create(asha, invoicesOf(other),
                invoice(elsewhere.toString(), line("Paper", "1", "100", null))));
        var otherRate = UUID.fromString(create(asha, taxRatesOf(other), taxRate("GST 18%", "18")));
        assertRefused("fk_invoice_lines_invoice", "UPDATE invoice_lines SET invoice_id = ?, position = 2"
                + " WHERE invoice_id = ?", otherInvoice, id);
        assertRefused("fk_invoice_lines_tax_rate", "UPDATE invoice_lines SET tax_rate_id = ? WHERE invoice_id = ?",
                otherRate, id);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM tax_rates"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission denied");
        assertThatThrownBy(() -> jdbc.update("UPDATE tax_rate_components SET percentage = 1"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission denied");
    }

    private void assertRefused(String constraint, String sql, Object... arguments) {
        assertThatThrownBy(() -> jdbc.update(sql, arguments))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining(constraint);
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }

    private Browser.Response events() {
        return asha.get("/api/v1/organizations/" + shop + "/audit-events");
    }

    private List<String> actions() {
        return events().json("$.events[*].action");
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
