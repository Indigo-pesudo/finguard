package com.finguard.invoicing;

import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.credit;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.issueBody;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.payment;
import static com.finguard.invoicing.InvoiceApi.paymentsOf;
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
import java.math.BigDecimal;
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
class CreditNoteIntegrationTest {

    private static final String CHANDIGARH_GSTIN = "04AAPFU0939F1Z3";

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String ravi;
    private String gst18;

    /** A regular business in Maharashtra that rounds its invoices to whole rupees. */
    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        useBusiness(details("Asha Traders", "27", "REGULAR", VALID_GSTIN, "INV")
                .replace("\"roundOffEnabled\": false", "\"roundOffEnabled\": true"));
    }

    private void useBusiness(String details) {
        shop = UUID.fromString(create(asha, ORGANIZATIONS, details));
        ravi = createContact(asha, shop, customer("Ravi Stores"));
        gst18 = create(asha, taxRatesOf(shop), taxRate("GST 18%", "18"));
    }

    // Amounts

    @Test
    void severalCreditsUseUpAnInvoiceToThePaisa() {
        // 899.99 at 18% and 100.25 exempt. 899.99 + 81.00 + 81.00 + 100.25 = 1162.24, rounded off by −0.24.
        var exempt = create(asha, taxRatesOf(shop), """
                {"name": "Exempt", "treatment": "EXEMPT", "percentage": null, "effectiveFrom": "2026-04-01",
                 "effectiveTo": null}""");
        var id = issued("1162.00", line("Chairs", "3", "333.33", "PERCENTAGE", "10", gst18),
                line("Rice", "1", "100.25", exempt));

        // 300.00 + 27.00 + 27.00 + 100.25. A part never takes the round-off.
        var first = credited(id, "454.25", 1, "300", 2, "100.25");
        assertThat(first.<String>json("$.creditNoteNumber")).isEqualTo("CN/26-27/0001");
        assertAmounts(first, "300.00", "100.25", "0.00", "454.25", "27.00", "27.00");
        assertBalance(id, "0.00", "454.25", "707.75", "UNPAID");
        // 9% of 300.05 is 27.0045.
        var second = credited(id, "354.05", 1, "300.05");
        assertAmounts(second, "300.05", "0.00", "0.00", "354.05", "27.00", "27.00");
        // 9% of the last 299.94 would be 26.99, but 27.00 of each tax is left.
        var left = asha.get(invoicesOf(shop) + "/" + id + "/creditable");
        assertThat(left.<String>json("$.outstanding")).isEqualTo("353.70");
        assertThat(left.<List<String>>json("$.everything.lines[*].amount")).containsExactly("299.94");
        var third = credited(id, "353.70", 1, "299.94");
        assertAmounts(third, "299.94", "0.00", "-0.24", "353.70", "27.00", "27.00");
        assertBalance(id, "0.00", "1162.00", "0.00", "CREDITED");
        assertThat(asha.get(invoicesOf(shop) + "/" + id + "/creditable").<Object>json("$.everything")).isNull();

        // Without the second one, exactly its amount is owed and can be credited again.
        voided(second);
        assertBalance(id, "0.00", "807.95", "354.05", "UNPAID");
        assertAmounts(credited(id, "354.05", 1, "300.05"), "300.05", "0.00", "0.00", "354.05", "27.00", "27.00");
        assertBalance(id, "0.00", "1162.00", "0.00", "CREDITED");
        // The invoice itself never changed.
        var invoice = asha.get(invoicesOf(shop) + "/" + id);
        assertThat(invoice.<String>json("$.total")).isEqualTo("1162.00");
        assertThat(invoice.<Integer>json("$.version")).isEqualTo(1);
    }

    @Test
    void oneCreditCanCoverAWholeInvoiceWithItsRoundOff() {
        var id = issued("1062.00", line("Chairs", "3", "333.33", "PERCENTAGE", "10", gst18));
        assertAmounts(credited(id, "1062.00", 1, "899.99"), "899.99", "0.00", "0.01", "1062.00", "81.00", "81.00");
        assertBalance(id, "0.00", "1062.00", "0.00", "CREDITED");
    }

    @Test
    void creditsIgstBetweenStates() {
        useBusiness(details("No round-off", "27", "REGULAR", VALID_GSTIN, "INV"));
        var gst12 = create(asha, taxRatesOf(shop), taxRate("GST 12%", "12"));
        var body = invoice(ravi, line("Desk", "2", "250.55", gst12))
                .replace("\"placeOfSupply\": \"27\"", "\"placeOfSupply\": \"29\"");
        var id = issuedBody(body, "561.23");
        // 12% of each half is 30.066, but the invoice has only 60.13.
        var first = credited(id, "280.62", 1, "250.55");
        assertThat(first.<List<String>>json("$.amounts.taxTotals[*].taxType")).containsExactly("IGST");
        assertAmounts(first, "250.55", "0.00", "0.00", "280.62", "30.07");
        assertAmounts(credited(id, "280.61", 1, "250.55"), "250.55", "0.00", "0.00", "280.61", "30.06");
        assertBalance(id, "0.00", "561.23", "0.00", "CREDITED");
    }

    @Test
    void creditsUtgst() {
        useBusiness(details("Chandigarh", "04", "REGULAR", CHANDIGARH_GSTIN, "INV"));
        var id = issuedBody(invoice(ravi, line("Desk", "1", "100", gst18))
                .replace("\"placeOfSupply\": \"27\"", "\"placeOfSupply\": \"04\""), "118.00");
        var note = credited(id, "59.00", 1, "50");
        assertThat(note.<List<String>>json("$.amounts.taxTotals[*].taxType")).containsExactly("CGST", "UTGST");
        assertAmounts(note, "50.00", "0.00", "0.00", "59.00", "4.50", "4.50");
    }

    @Test
    void anInvoiceWithoutGstHasACreditWithoutTax() {
        useBusiness(details("Unregistered", "27", "UNREGISTERED", null, "INV"));
        var id = issued("100.00", line("Paper", "1", "100", null));
        assertAmounts(credited(id, "40.00", 1, "40"), "0.00", "0.00", "0.00", "40.00");
        assertBalance(id, "0.00", "40.00", "60.00", "UNPAID");
    }

    @Test
    void usesTheTaxesOfTheInvoiceAndKeepsItsOwnCopy() {
        var id = paper();
        asha.post(taxRatesOf(shop) + "/" + gst18 + "/retire", "");
        var note = credited(id, "118.00", 1, "100");
        assertThat(asha.put(ORGANIZATIONS + "/" + shop + "?version=0", details("Renamed")).status()).isEqualTo(200);
        var saved = asha.get(ORGANIZATIONS + "/" + shop + "/credit-notes/" + note.json("$.id"));
        assertThat(saved.body()).isEqualTo(note.body());
        assertThat(saved.<String>json("$.seller.name")).isEqualTo("Asha Traders");
        assertThat(saved.<String>json("$.seller.gstin")).isEqualTo(VALID_GSTIN);
        assertThat(saved.<String>json("$.customer.name")).isEqualTo("Ravi Stores");
        assertThat(saved.<String>json("$.invoiceNumber")).isEqualTo("INV/26-27/0001");
        assertThat(saved.<String>json("$.invoiceDate")).isEqualTo("2026-12-27");
        assertThat(saved.<String>json("$.reason")).isEqualTo("Goods returned");
    }

    @Test
    void thePreviewShowsTheSameAmountsAndSavesNothing() {
        var id = paper();
        var preview = asha.post(creditsOf(id) + "/preview", credit(null, 1, "50"));
        assertThat(preview.status()).as(preview.body()).isEqualTo(200);
        assertThat(preview.<String>json("$.outstandingAfter")).isEqualTo("59.00");
        assertThat(count("credit_notes")).isZero();
        assertThat(credited(id, "59.00", 1, "50").<Object>json("$.amounts"))
                .isEqualTo(preview.<Object>json("$.amounts"));
        assertThat(count("credit_note_sequences")).isEqualTo(1);
    }

    // Limits

    @Test
    void refusesWrongLinesAmountsAndDates() {
        var id = paper();
        var path = creditsOf(id);
        assertFieldError(asha.post(path, credit("118.00", 1, "100.01")), "lines[0].amount");
        assertFieldError(asha.post(path, credit("118.00", 1, "0")), "lines[0].amount");
        assertFieldError(asha.post(path, credit("118.00", 1, "-1")), "lines[0].amount");
        assertFieldError(asha.post(path, credit("118.00", 1, "1.001")), "lines[0].amount");
        assertFieldError(asha.post(path, credit("118.00", 2, "1")), "lines[0].lineNumber");
        assertFieldError(asha.post(path, credit("118.00", 1, "1", 1, "1")), "lines[1].lineNumber");
        assertFieldError(asha.post(path, credit("118.00")), "lines");
        var body = credit("118.00", 1, "100");
        assertFieldError(asha.post(path, body.replace("Goods returned", "  ")), "reason");
        assertFieldError(asha.post(path, body.replace("2026-12-28", "2026-12-26")), "creditDate");
        var tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1).toString();
        assertFieldError(asha.post(path, body.replace("2026-12-28", tomorrow)), "creditDate");
        for (var total : List.of("117.99", "118")) {
            assertCode(asha.post(path, credit(total, 1, "100")), "AMOUNTS_CHANGED");
        }
        assertCode(asha.post(path, credit(null, 1, "100")), "AMOUNTS_CHANGED");
        assertThat(count("credit_notes")).isZero();
        assertThat(actions()).startsWith("INVOICE_ISSUED");
    }

    @Test
    void neverCreditsMoreThanIsStillOwed() {
        var id = paper();
        pay(id, "60");
        assertBalance(id, "60.00", "0.00", "58.00", "PARTLY_PAID");
        // 49.15 + 4.42 + 4.42 = 57.99, and 49.16 + 4.42 + 4.42 = 58.00.
        assertFieldError(asha.post(creditsOf(id), credit("59.00", 1, "50")), "lines");
        credited(id, "57.99", 1, "49.15");
        assertBalance(id, "60.00", "57.99", "0.01", "PARTLY_PAID");
        voidLatest(id);
        credited(id, "58.00", 1, "49.16");
        // Paid, because some of it was.
        assertBalance(id, "60.00", "58.00", "0.00", "PAID");
        assertCode(asha.post(creditsOf(id), credit("1.18", 1, "1")), "NOTHING_OWED");
        assertThat(asha.post(paymentsOf(shop), payment(ravi, "0.01", id, "0.01")).status()).isEqualTo(400);
    }

    @Test
    void onlyIssuedInvoicesCanBeCreditedAndACreditedOneCannotBeVoided() {
        var draft = create(asha, invoicesOf(shop), invoice(ravi, line("Paper", "1", "100", gst18)));
        assertCode(asha.post(creditsOf(draft), credit("118.00", 1, "100")), "INVOICE_NOT_ISSUED");
        assertCode(asha.get(invoicesOf(shop) + "/" + draft + "/creditable"), "INVOICE_NOT_ISSUED");
        var id = paper();
        var note = credited(id, "11.80", 1, "10");
        var path = invoicesOf(shop) + "/" + id + "/void";
        assertCode(asha.post(path, voidBody(1, "Mistake")), "INVOICE_HAS_CREDIT_NOTES");
        voided(note);
        assertThat(asha.post(path, voidBody(1, "Mistake")).status()).isEqualTo(200);
        assertCode(asha.post(creditsOf(id), credit("118.00", 1, "100")), "INVOICE_NOT_ISSUED");
        assertThat(asha.get(creditsOf(id)).<List<String>>json("$[*].voided.reason")).containsExactly("Wrong line");
    }

    // Voiding

    @Test
    void voidingKeepsTheCreditNoteAndTheInvoiceIsOwedAgain() {
        var id = paper();
        var note = credited(id, "118.00", 1, "100");
        var path = ORGANIZATIONS + "/" + shop + "/credit-notes/" + note.json("$.id") + "/void";
        assertFieldError(asha.post(path, "{\"reason\": \" \"}"), "reason");
        var voided = voided(note);
        assertThat(voided.<String>json("$.voided.reason")).isEqualTo("Wrong line");
        assertThat(voided.<String>json("$.amounts.total")).isEqualTo("118.00");
        assertBalance(id, "0.00", "0.00", "118.00", "UNPAID");
        assertCode(asha.post(path, "{\"reason\": \"Again\"}"), "CREDIT_NOTE_ALREADY_VOID");
        assertThat(actions()).startsWith("CREDIT_NOTE_VOIDED", "CREDIT_NOTE_ISSUED", "INVOICE_ISSUED");
        assertThat(events().<String>json("$.events[0].changes.voidReason.after")).isEqualTo("Wrong line");
        assertThat(events().<String>json("$.events[1].changes.creditReason.after")).isEqualTo("Goods returned");
        // Its number is not used again.
        assertThat(credited(id, "118.00", 1, "100").<String>json("$.creditNoteNumber")).isEqualTo("CN/26-27/0002");
    }

    // Numbers

    @Test
    void numbersNeverMatchAnInvoiceNumber() {
        useBusiness(details("Uses CN", "27", "REGULAR", VALID_GSTIN, "CN"));
        var id = paper();
        assertThat(number(credited(id, "1.18", 1, "1"))).isEqualTo("CRN/26-27/0001");
        // Even after another prefix is chosen, because this year has invoices with the old one.
        usePrefix("INV", 0);
        assertThat(number(credited(id, "1.18", 1, "1"))).isEqualTo("CRN/26-27/0002");
        usePrefix("CRN", 1);
        var draft = create(asha, invoicesOf(shop), invoice(ravi, line("Paper", "1", "100", gst18)));
        assertCode(asha.post(invoicesOf(shop) + "/" + draft + "/issue", issueBody(0, "118.00")),
                "PREFIX_USED_BY_CREDIT_NOTES");
        assertThat(number(credited(id, "1.18", 1, "1"))).isEqualTo("CDN/26-27/0003");
    }

    @Test
    void datesFollowTheNumbersAndEachYearCountsForItself() {
        var exempt = create(asha, taxRatesOf(shop), """
                {"name": "Exempt", "treatment": "EXEMPT", "percentage": null, "effectiveFrom": "2020-04-01",
                 "effectiveTo": null}""");
        var old = issuedBody(invoice(ravi, line("Rice", "1", "100", exempt)).replace("2026-12-27", "2026-03-30"),
                "100.00");
        assertThat(number(created(old, credit("1.00", 1, "1").replace("2026-12-28", "2026-03-31"))))
                .isEqualTo("CN/25-26/0001");
        assertThat(number(credited(old, "1.00", 1, "1"))).isEqualTo("CN/26-27/0001");
        assertFieldError(asha.post(creditsOf(old), credit("1.00", 1, "1").replace("2026-12-28", "2026-12-27")),
                "creditDate");
    }

    // At the same time

    @Test
    void creditsAndPaymentsAtOnceNeverExceedTheInvoice() throws Exception {
        for (int round = 0; round < 4; round++) {
            var id = paper();
            var results = atOnce(IntStream.range(0, 8).<Callable<Browser.Response>>mapToObj(i -> () -> i % 2 == 0
                    ? asha.post(creditsOf(id), credit("35.40", 1, "30"))
                    : asha.post(paymentsOf(shop), payment(ravi, "35.40", id, "35.40"))).toList());
            // Three times 35.40 is 106.20, and a fourth would be more than 118.
            assertThat(results.stream().map(Browser.Response::status).sorted())
                    .containsExactly(201, 201, 201, 400, 400, 400, 400, 400);
            assertThat(asha.get(invoicesOf(shop) + "/" + id).<String>json("$.balance.outstanding")).isEqualTo("11.80");
        }
    }

    @Test
    void aCreditAndAVoidOfTheInvoiceAtOnceNeverBothSucceed() throws Exception {
        for (int i = 0; i < 6; i++) {
            var id = paper();
            var results = atOnce(List.of(() -> asha.post(creditsOf(id), credit("118.00", 1, "100")),
                    () -> asha.post(invoicesOf(shop) + "/" + id + "/void", voidBody(1, "Mistake"))));
            assertThat(results.stream().filter(r -> r.status() < 300)).hasSize(1);
        }
    }

    @Test
    void sendingTheSameFormManyTimesAtOnceIssuesOneCreditNote() throws Exception {
        var id = paper();
        var key = UUID.randomUUID().toString();
        var results = atOnce(IntStream.range(0, 8).<Callable<Browser.Response>>mapToObj(
                i -> () -> asha.postWithKey(creditsOf(id), credit("59.00", 1, "50"), key)).toList());
        assertThat(results).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertThat(results.stream().map(Browser.Response::body).distinct()).hasSize(1);
        assertThat(count("credit_notes")).isEqualTo(1);
        // Written differently, but the same.
        assertThat(asha.postWithKey(creditsOf(id), credit("59.00", 1, "50.00"), key).status()).isEqualTo(201);
        assertCode(asha.postWithKey(creditsOf(id), credit("58.82", 1, "49.85"), key), "IDEMPOTENCY_KEY_USED");
        assertCode(asha.postWithKey(creditsOf(paper()), credit("59.00", 1, "50"), key), "IDEMPOTENCY_KEY_USED");
        assertThat(count("credit_notes")).isEqualTo(1);
        assertThat(actions()).filteredOn("CREDIT_NOTE_ISSUED"::equals).hasSize(1);
    }

    @Test
    void onlyOneOfManySimultaneousVoidsWins() throws Exception {
        var path = ORGANIZATIONS + "/" + shop + "/credit-notes/" + credited(paper(), "118.00", 1, "100").json("$.id")
                + "/void";
        var results = atOnce(IntStream.range(0, 6).<Callable<Browser.Response>>mapToObj(
                i -> () -> asha.post(path, "{\"reason\": \"Mistake\"}")).toList());
        assertThat(results.stream().map(Browser.Response::status).sorted())
                .containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(actions()).filteredOn("CREDIT_NOTE_VOIDED"::equals).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREDIT_NOTE_ISSUED", "CREDIT_NOTE_VOIDED"})
    void nothingIsSavedWhenTheActivityLogFails(String action) throws SQLException {
        var id = paper();
        var note = credited(id, "11.80", 1, "10");
        TestDatabase.execute(postgres, "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> '" + action
                + "') NOT VALID");
        try {
            var response = action.equals("CREDIT_NOTE_ISSUED") ? asha.post(creditsOf(id), credit("11.80", 1, "10"))
                    : asha.post(ORGANIZATIONS + "/" + shop + "/credit-notes/" + note.json("$.id") + "/void",
                            "{\"reason\": \"Mistake\"}");
            assertThat(response.status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertBalance(id, "0.00", "11.80", "106.20", "UNPAID");
        assertThat(number(credited(id, "11.80", 1, "10"))).isEqualTo("CN/26-27/0002");
    }

    // Everywhere else

    @Test
    void everyFigureUsesTheLowerBalanceAndCashStaysTheSame() {
        var id = paper();
        var whole = paper();
        pay(id, "20");
        credited(id, "59.00", 1, "50");
        credited(whole, "118.00", 1, "100");
        var base = ORGANIZATIONS + "/" + shop;
        var period = "?from=2026-12-01&to=2026-12-31";
        // 118 − 20 − 59 = 39.
        assertThat(asha.get(base + "/reports/summary" + period).body()).contains("\"39.00\"").contains("\"20.00\"")
                .doesNotContain("98.00").doesNotContain("157.00");
        assertThat(asha.get(base + "/reports/receivables-aging").body()).contains("\"39.00\"")
                .doesNotContain("98.00").doesNotContain("157.00");
        assertThat(asha.get(base + "/forecast").<List<String>>json("$.expectedInvoices[*].amount"))
                .containsExactly("39.00");
        assertThat(ids("OUTSTANDING")).containsExactly(id);
        assertThat(ids("PARTLY_PAID")).containsExactly(id);
        assertThat(ids("CREDITED")).containsExactly(whole);
        assertThat(ids("PAID")).isEmpty();
        pay(id, "39");
        assertThat(ids("PAID")).containsExactly(id);
        assertThat(asha.get(base + "/reports/corrections" + period).body()).doesNotContain("Ravi");
    }

    // Database rules

    @Test
    void theDatabaseRefusesAnyChangeAndWrongLinks() {
        var id = paper();
        var note = UUID.fromString(credited(id, "11.80", 1, "10").json("$.id"));
        assertRefused("Credit notes are permanent", "UPDATE credit_notes SET reason = 'Other' WHERE id = ?", note);
        assertRefused("Credit notes are permanent",
                "UPDATE credit_notes SET total = 1, voided_at = now(), voided_by = issued_by, void_reason = 'x'");
        assertRefused("permission denied", "DELETE FROM credit_notes");
        for (var table : List.of("credit_note_lines", "credit_note_line_taxes", "settlement_adjustments")) {
            assertRefused("permission denied", "DELETE FROM " + table);
            assertRefused("permission denied", "UPDATE " + table + " SET organization_id = organization_id");
        }
        jdbc.update("UPDATE credit_notes SET voided_at = now(), voided_by = issued_by, void_reason = 'Mistake'");
        assertRefused("Credit notes are permanent",
                "UPDATE credit_notes SET voided_at = NULL, voided_by = NULL, void_reason = NULL");

        // Nothing can be added later. The line of another invoice and another customer are refused too.
        var copyLine = """
                INSERT INTO credit_note_lines (id, organization_id, invoice_id, credit_note_id, invoice_line_id, position,
                    description, taxable_amount, tax_amount, total)
                SELECT gen_random_uuid(), organization_id, ?, ?, id, 2, 'More', 1, 0, 1 FROM invoice_lines
                WHERE invoice_id = ?""";
        var two = issued("236.00", line("A", "1", "100", gst18), line("B", "1", "100", gst18));
        var other = UUID.fromString(credited(two, "11.80", 1, "10").json("$.id"));
        assertRefused("does not add up", copyLine + " AND position = 2", UUID.fromString(two), other,
                UUID.fromString(two));
        assertRefused("fk_credit_note_lines_invoice_line", copyLine, UUID.fromString(two), other, UUID.fromString(id));
        assertRefused("fk_credit_note_lines_credit_note", copyLine, UUID.fromString(id), other, UUID.fromString(id));
        assertRefused("does not add up", """
                INSERT INTO credit_note_line_taxes SELECT organization_id, id, 'IGST', 18, 1 FROM credit_note_lines""");

        var meera = UUID.fromString(createContact(asha, shop, customer("Meera")));
        var business = shop;
        useBusiness(details("Other", "27", "REGULAR", VALID_GSTIN, "INV"));
        var copyNote = """
                INSERT INTO credit_notes SELECT (jsonb_populate_record(c, jsonb_build_object('id', gen_random_uuid(),
                    'idempotency_key', gen_random_uuid(), 'sequence_number', 9, 'credit_note_number', 'CN/26-27/0009',
                    'organization_id', ?, 'customer_id', ?))).* FROM credit_notes c WHERE id = ?""";
        assertRefused("fk_credit_notes_invoice", copyNote, business, meera, other);
        assertRefused("fk_credit_notes_invoice", copyNote, shop, UUID.fromString(ravi), other);
        // A credit note without lines, or one that does not settle anything, is not possible.
        var customer = jdbc.queryForObject("SELECT customer_id FROM credit_notes WHERE id = ?", UUID.class, other);
        assertRefused("does not add up", copyNote, business, customer, other);
        assertRefused("fk_settlement_adjustments_credit_note", """
                INSERT INTO settlement_adjustments SELECT gen_random_uuid(), organization_id, customer_id, invoice_id,
                    'CREDIT_NOTE', gen_random_uuid(), 5 FROM credit_notes WHERE id = ?""", other);
    }

    private String creditsOf(String invoiceId) {
        return invoicesOf(shop) + "/" + invoiceId + "/credit-notes";
    }

    /** 100 and 18% GST: 118. */
    private String paper() {
        return issued("118.00", line("Paper", "1", "100", gst18));
    }

    private String issued(String total, String... lines) {
        return issuedBody(invoice(ravi, lines), total);
    }

    private String issuedBody(String body, String total) {
        var id = create(asha, invoicesOf(shop), body);
        var response = InvoiceApi.issue(asha, shop, id, total);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return id;
    }

    private Browser.Response credited(String invoiceId, String total, Object... lines) {
        return created(invoiceId, credit(total, lines));
    }

    private Browser.Response created(String invoiceId, String body) {
        var response = asha.post(creditsOf(invoiceId), body);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return response;
    }

    private Browser.Response voided(Browser.Response note) {
        var response = asha.post(ORGANIZATIONS + "/" + shop + "/credit-notes/" + note.json("$.id") + "/void",
                "{\"reason\": \" Wrong line \"}");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    private void voidLatest(String invoiceId) {
        List<String> ids = asha.get(creditsOf(invoiceId)).json("$[*].id");
        assertThat(asha.post(ORGANIZATIONS + "/" + shop + "/credit-notes/" + ids.getFirst() + "/void",
                "{\"reason\": \"Mistake\"}").status()).isEqualTo(200);
    }

    private void pay(String invoiceId, String amount) {
        create(asha, paymentsOf(shop), payment(ravi, amount, invoiceId, amount));
    }

    private void usePrefix(String prefix, int version) {
        var response = asha.put(ORGANIZATIONS + "/" + shop + "?version=" + version,
                details("Uses CN", "27", "REGULAR", VALID_GSTIN, prefix));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    private static String number(Browser.Response note) {
        return note.json("$.creditNoteNumber");
    }

    private static void assertAmounts(Browser.Response note, String taxable, String exempt, String roundOff,
            String total, String... taxes) {
        assertThat(note.<String>json("$.amounts.taxableTotal")).isEqualTo(taxable);
        assertThat(note.<String>json("$.amounts.exemptTotal")).isEqualTo(exempt);
        assertThat(note.<List<String>>json("$.amounts.taxTotals[*].amount")).containsExactly(taxes);
        assertThat(note.<String>json("$.amounts.roundOffAmount")).isEqualTo(roundOff);
        assertThat(note.<String>json("$.amounts.total")).isEqualTo(total);
    }

    private void assertBalance(String invoiceId, String received, String credited, String outstanding, String status) {
        assertThat(asha.get(invoicesOf(shop) + "/" + invoiceId).<Map<String, Object>>json("$.balance"))
                .containsEntry("received", received).containsEntry("credited", credited)
                .containsEntry("outstanding", outstanding).containsEntry("status", status);
        // No screen may show an invoice whose parts do not add up.
        assertThat(new BigDecimal(received).add(new BigDecimal(credited)).add(new BigDecimal(outstanding)))
                .isEqualByComparingTo(asha.get(invoicesOf(shop) + "/" + invoiceId).<String>json("$.total"));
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
