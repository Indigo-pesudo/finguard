package com.finguard.invoicing;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.issueBody;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.taxRate;
import static com.finguard.invoicing.InvoiceApi.taxRatesOf;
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
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IssueInvoiceIntegrationTest {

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
        shop = UUID.fromString(create(asha, ORGANIZATIONS, business("Asha Traders", "REGULAR")));
        invoices = invoicesOf(shop);
        ravi = createContact(asha, shop, customer("Ravi Stores"));
        gst18 = create(asha, taxRatesOf(shop), taxRate("GST 18%", "18"));
    }

    // Issuing

    @Test
    void issuingGivesTheNextNumberAndATitle() {
        var first = issued(paper("100"));
        assertThat(first.<String>json("$.status")).isEqualTo("ISSUED");
        assertThat(first.<String>json("$.total")).isEqualTo("118.00");
        assertThat(first.<String>json("$.issued.invoiceNumber")).isEqualTo("INV/26-27/0001");
        assertThat(first.<String>json("$.issued.documentType")).isEqualTo("TAX_INVOICE");
        assertThat(issued(paper("100")).<String>json("$.issued.invoiceNumber")).isEqualTo("INV/26-27/0002");
        assertThat(actions()).startsWith("INVOICE_ISSUED");
        assertThat(events().<String>json("$.events[0].changes.invoiceNumber.after")).isEqualTo("INV/26-27/0002");
    }

    @Test
    void eachFinancialYearAndBusinessCountsForItself() {
        var exempt = exemptRate();
        var body = invoice(ravi, line("Rice", "1", "100", exempt));
        assertThat(number(issued(body.replace("2026-12-27", "2026-04-01")))).isEqualTo("INV/26-27/0001");
        assertThat(number(issued(body.replace("2026-12-27", "2026-03-31")))).isEqualTo("INV/25-26/0001");

        var other = UUID.fromString(create(asha, ORGANIZATIONS, business("Other", "UNREGISTERED")));
        var id = create(asha, invoicesOf(other),
                invoice(createContact(asha, other, customer("Someone")), line("Rice", "1", "100", null)));
        assertThat(number(InvoiceApi.issue(asha, other, id, "100.00"))).isEqualTo("INV/26-27/0001");
    }

    @Test
    void simultaneousIssuingLeavesNoGapsOrDuplicates() throws Exception {
        var ids = IntStream.range(0, 8).mapToObj(i -> create(asha, invoices, paper("100"))).toList();
        try (var pool = Executors.newFixedThreadPool(8)) {
            var tasks = ids.stream().<Callable<Browser.Response>>map(id -> () -> issue(id, "118.00")).toList();
            assertThat(pool.invokeAll(tasks).stream().map(f -> number(f.resultNow())).sorted()).containsExactly(
                    "INV/26-27/0001", "INV/26-27/0002", "INV/26-27/0003", "INV/26-27/0004",
                    "INV/26-27/0005", "INV/26-27/0006", "INV/26-27/0007", "INV/26-27/0008");
        }
    }

    @Test
    void clickingTwiceUsesOneNumber() throws Exception {
        var id = create(asha, invoices, paper("100"));
        try (var pool = Executors.newFixedThreadPool(4)) {
            var task = (Callable<Integer>) () -> issue(id, "118.00").status();
            assertThat(pool.invokeAll(List.of(task, task, task, task)).stream().map(f -> f.resultNow()).sorted())
                    .containsExactly(200, 409, 409, 409);
        }
        assertThat(issue(id, "118.00").<String>json("$.code")).isEqualTo("INVOICE_NOT_DRAFT");
        assertThat(lastNumber()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "audit_events ADD CONSTRAINT break_it CHECK (action <> 'INVOICE_ISSUED') NOT VALID",
            "invoices ADD CONSTRAINT break_it CHECK (status <> 'ISSUED') NOT VALID",
            "invoice_sequences ADD CONSTRAINT break_it CHECK (last_number <> 2) NOT VALID"})
    void aFailureAtAnyStepSavesNothingAndFreesTheNumber(String breakage) throws SQLException {
        issued(paper("100"));
        var id = create(asha, invoices, paper("100"));
        TestDatabase.execute(postgres, "ALTER TABLE " + breakage);
        try {
            assertThat(issue(id, "118.00").status()).isGreaterThanOrEqualTo(400);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE " + breakage.split(" ")[0] + " DROP CONSTRAINT break_it");
        }
        assertThat(asha.get(invoices + "/" + id).<String>json("$.status")).isEqualTo("DRAFT");
        assertThat(lastNumber()).isEqualTo(1);
        assertThat(actions()).startsWith("INVOICE_DRAFT_CREATED");
        assertThat(number(issue(id, "118.00"))).isEqualTo("INV/26-27/0002");
    }

    // Dates and numbers

    @Test
    void refusesFutureDatesAndDatesBeforeTheLatestInvoice() {
        var tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);
        var future = paper("100").replace("2026-12-27", tomorrow.toString())
                .replace("2027-01-26", tomorrow.toString());
        assertRefused(future, "118.00", "invoiceDate");

        var voided = issued(paper("100"));
        asha.post(invoices + "/" + voided.<String>json("$.id") + "/void", voidBody(1, "Mistake"));
        assertRefused(paper("100").replace("2026-12-27", "2026-12-26"), "118.00", "invoiceDate");
        assertThat(number(issued(paper("100")))).isEqualTo("INV/26-27/0002");
    }

    @Test
    void refusesMoreThan99999InvoicesAYear() {
        issued(paper("100"));
        jdbc.update("UPDATE invoice_sequences SET last_number = 99998");
        assertThat(number(issued(paper("100")))).isEqualTo("INV/26-27/99999");
        var id = create(asha, invoices, paper("100"));
        assertThat(issue(id, "118.00").<String>json("$.code")).isEqualTo("NO_NUMBERS_LEFT");
    }

    // What the user reviewed

    @Test
    void refusesAnOldVersionOrAnotherTotal() {
        var id = create(asha, invoices, paper("100"));
        assertThat(issue(id, "117.00").<String>json("$.code")).isEqualTo("AMOUNTS_CHANGED");
        asha.put(invoices + "/" + id + "?version=0", paper("200"));
        assertThat(issue(id, "118.00").<String>json("$.code")).isEqualTo("CHANGED_BY_SOMEONE_ELSE");
    }

    @Test
    void refusesWhenSettingsChangedTheTaxesEvenIfTheTotalIsTheSame() {
        var id = create(asha, invoices, paper("100"));
        // A business in Karnataka charges IGST on this sale. 9% + 9% and 18% come to the same total.
        jdbc.update("UPDATE organizations SET state_code = '29', gstin = NULL, gst_status = 'UNREGISTERED' WHERE id = ?",
                shop);
        assertThat(issue(id, "118.00").status()).isEqualTo(400);
        jdbc.update("UPDATE organizations SET gstin = '29AAPFU0939F1ZR', gst_status = 'REGULAR' WHERE id = ?", shop);
        assertThat(issue(id, "118.00").<String>json("$.code")).isEqualTo("AMOUNTS_CHANGED");

        assertThat(asha.put(invoices + "/" + id + "?version=0", paper("100")).status()).isEqualTo(200);
        var issued = asha.post(invoices + "/" + id + "/issue", issueBody(1, "118.00"));
        assertThat(issued.<List<String>>json("$.taxTotals[*].taxType")).containsExactly("IGST");
    }

    @Test
    void refusesARetiredRateAndAnArchivedCustomer() {
        var id = create(asha, invoices, paper("100"));
        asha.post(contactsOf(shop) + "/" + ravi + "/archive", "");
        assertFieldError(issue(id, "118.00"), "customerId");
        asha.post(contactsOf(shop) + "/" + ravi + "/restore", "");
        asha.post(taxRatesOf(shop) + "/" + gst18 + "/retire", "");
        assertFieldError(issue(id, "118.00"), "lines[0].taxRateId");
    }

    // GST rules 46, 46A and 49

    @Test
    void taxableAndExemptItemsTogetherAreOnlyForCustomersWithoutAGstin() {
        var exempt = exemptRate();
        var lines = new String[] {line("Paper", "1", "100", gst18), line("Rice", "1", "50", exempt)};
        var both = issued(invoice(ravi, lines));
        assertThat(both.<String>json("$.issued.documentType")).isEqualTo("INVOICE_CUM_BILL_OF_SUPPLY");
        // The tax of 18.00 must be 18% of the taxable amount, so exempt items are separate.
        assertThat(both.<Map<String, Object>>json("$")).containsEntry("grossTotal", "150.00")
                .containsEntry("taxableTotal", "100.00").containsEntry("exemptTotal", "50.00")
                .containsEntry("total", "168.00");
        var registered = createContact(asha, shop, withAddress(contact("Meera", true, false, "27", VALID_GSTIN)));
        assertRefused(invoice(registered, lines), "168.00", "lines");
        assertThat(issued(invoice(registered, lines[1])).<String>json("$.issued.documentType"))
                .isEqualTo("BILL_OF_SUPPLY");
    }

    @Test
    void asksForTheAddressWhenTheRulesNeedIt() {
        var registered = createContact(asha, shop, contact("Meera", true, false, "27", VALID_GSTIN));
        assertRefused(invoice(registered, line("Paper", "1", "100", gst18)), "118.00", "customerId");
        assertThat(issued(paper("49999.99")).status()).isEqualTo(200);
        assertRefused(paper("50000"), "59000.00", "customerId");
        assertThat(issued(invoice(ravi, line("Rice", "1", "50000", exemptRate()))).status()).isEqualTo(200);
    }

    @ParameterizedTest
    @CsvSource({"COMPOSITION, BILL_OF_SUPPLY", "UNREGISTERED, INVOICE"})
    void businessesThatCannotChargeGstUseOtherTitles(String gstStatus, String title) {
        var other = UUID.fromString(create(asha, ORGANIZATIONS, business("Other", gstStatus)));
        var id = create(asha, invoicesOf(other),
                invoice(createContact(asha, other, customer("Someone")), line("Tea", "1", "60000", null)));
        var issued = InvoiceApi.issue(asha, other, id, "60000.00");
        assertThat(issued.<String>json("$.issued.documentType")).isEqualTo(title);
        assertThat(issued.<String>json("$.issued.sellerGstStatus")).isEqualTo(gstStatus);
    }

    // Permanent copies

    @Test
    void laterChangesDoNotAlterAnIssuedInvoice() {
        var id = issued(paper("333.33")).<String>json("$.id");
        var before = asha.get(invoices + "/" + id).body();
        var listBefore = asha.get(invoices + "?status=ISSUED").body();

        assertThat(asha.put(ORGANIZATIONS + "/" + shop + "?version=0", business("Renamed", "REGULAR")
                .replace("1 Test Road", "9 New Road").replace("\"INV\"", "\"NEW\"").replace("false", "true"))
                .status()).isEqualTo(200);
        assertThat(asha.put(contactsOf(shop) + "/" + ravi + "?version=0",
                withAddress(contact("Someone Else", true, false, "29", null))).status()).isEqualTo(200);
        asha.post(taxRatesOf(shop) + "/" + gst18 + "/retire", "");

        assertThat(asha.get(invoices + "/" + id).body()).isEqualTo(before)
                .contains("Asha Traders", "1 Test Road", "Ravi Stores", "INV/26-27/0001").doesNotContain("Renamed");
        assertThat(asha.get(invoices + "?status=ISSUED").body()).isEqualTo(listBefore);
    }

    @Test
    void anIssuedInvoiceCannotBeEditedOrDeletedEvenInTheDatabase() {
        var id = issued(paper("100")).<String>json("$.id");
        var one = invoices + "/" + id + "?version=1";
        assertThat(asha.put(one, paper("1")).<String>json("$.code")).isEqualTo("INVOICE_NOT_DRAFT");
        assertThat(asha.delete(one).<String>json("$.code")).isEqualTo("INVOICE_NOT_DRAFT");

        for (var sql : List.of("UPDATE invoices SET customer_name = 'X'", "UPDATE invoices SET status = 'DRAFT'",
                "UPDATE invoices SET status = 'VOID', voided_at = now(), void_reason = 'X', due_date = due_date + 1",
                "DELETE FROM invoices", "UPDATE invoice_lines SET description = 'X'", "DELETE FROM invoice_lines",
                "INSERT INTO invoice_lines SELECT gen_random_uuid(), organization_id, invoice_id, 2, description, hsn_sac,"
                        + " quantity, unit, unit_price, gross, discount_type, discount_value, discount_amount,"
                        + " taxable_amount, tax_rate_id, tax_rate_name, tax_treatment, tax_amount, total"
                        + " FROM invoice_lines",
                "UPDATE invoice_line_taxes SET tax_type = 'UTGST' WHERE tax_type = 'SGST'",
                "DELETE FROM invoice_line_taxes")) {
            assertThatThrownBy(() -> jdbc.update(sql)).as(sql).isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("permanent");
        }
    }

    // Voiding

    @Test
    void voidingKeepsTheInvoiceAndItsNumber() {
        var id = issued(paper("100")).<String>json("$.id");
        var path = invoices + "/" + id + "/void";
        assertFieldError(asha.post(path, voidBody(1, "  ")), "reason");
        assertFieldError(asha.post(path, voidBody(1, "x".repeat(501))), "reason");
        assertThat(asha.post(path, voidBody(0, "Old")).<String>json("$.code")).isEqualTo("CHANGED_BY_SOMEONE_ELSE");

        var voided = asha.post(path, voidBody(1, " Wrong customer "));
        assertThat(voided.<String>json("$.status")).isEqualTo("VOID");
        assertThat(voided.<String>json("$.voided.reason")).isEqualTo("Wrong customer");
        assertThat(number(voided)).isEqualTo("INV/26-27/0001");
        assertThat(voided.<String>json("$.total")).isEqualTo("118.00");
        assertThat(events().<Map<String, Map<String, String>>>json("$.events[0].changes").get("voidReason"))
                .containsEntry("after", "Wrong customer");

        assertThat(asha.post(path, voidBody(2, "Again")).<String>json("$.code")).isEqualTo("INVOICE_NOT_ISSUED");
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET void_reason = 'X'")).hasMessageContaining("permanent");
        assertThat(number(issued(paper("100")))).isEqualTo("INV/26-27/0002");
    }

    @Test
    void aDraftCannotBeVoided() {
        var id = create(asha, invoices, paper("100"));
        assertThat(asha.post(invoices + "/" + id + "/void", voidBody(0, "No")).<String>json("$.code"))
                .isEqualTo("INVOICE_NOT_ISSUED");
    }

    @Test
    void theListCanShowOneStatus() {
        issued(paper("1"));
        create(asha, invoices, paper("2"));
        assertThat(totals("")).containsExactly("2.36", "1.18");
        assertThat(totals("?status=DRAFT")).containsExactly("2.36");
        assertThat(totals("?status=ISSUED")).containsExactly("1.18");
        assertThat(totals("?status=VOID")).isEmpty();
        assertThat(asha.get(invoices + "?status=OTHER").status()).isEqualTo(400);
    }

    private String paper(String price) {
        return invoice(ravi, line("Paper", "1", price, gst18));
    }

    private String exemptRate() {
        return create(asha, taxRatesOf(shop), """
                {"name": "Exempt", "treatment": "EXEMPT", "percentage": null, "effectiveFrom": "2025-04-01",
                 "effectiveTo": null}""");
    }

    private static String business(String name, String gstStatus) {
        return details(name, "27", gstStatus, gstStatus.equals("UNREGISTERED") ? null : VALID_GSTIN, "INV");
    }

    private static String withAddress(String contact) {
        return contact.replace("\"address\": null", "\"address\": \"5 Lake Road\"");
    }

    private Browser.Response issue(String id, String total) {
        return InvoiceApi.issue(asha, shop, id, total);
    }

    /** Creates a draft and issues it with the total that was calculated. */
    private Browser.Response issued(String body) {
        var id = create(asha, invoices, body);
        var response = issue(id, asha.get(invoices + "/" + id).json("$.total"));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    private void assertRefused(String body, String total, String field) {
        assertFieldError(issue(create(asha, invoices, body), total), field);
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }

    private static String number(Browser.Response response) {
        return response.json("$.issued.invoiceNumber");
    }

    private int lastNumber() {
        return jdbc.queryForObject("SELECT last_number FROM invoice_sequences", Integer.class);
    }

    private List<String> totals(String query) {
        return asha.get(invoices + query).json("$.invoices[*].total");
    }

    private Browser.Response events() {
        return asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
    }

    private List<String> actions() {
        return events().json("$.events[*].action");
    }
}
