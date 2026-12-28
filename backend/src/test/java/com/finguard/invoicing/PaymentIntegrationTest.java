package com.finguard.invoicing;

import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.issue;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.payment;
import static com.finguard.invoicing.InvoiceApi.paymentsOf;
import static com.finguard.invoicing.InvoiceApi.voidBody;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.createBusiness;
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
import java.util.concurrent.TimeUnit;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PaymentIntegrationTest {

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

    /** An unregistered business, so invoice totals are simply the prices. */
    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        payments = paymentsOf(shop);
        ravi = createContact(asha, shop, customer("Ravi Stores"));
    }

    // Recording

    @Test
    void partPaymentsLowerTheBalanceUntilTheInvoiceIsPaid() {
        var id = issued("1000");
        assertBalance(id, "0.00", "1000.00", "UNPAID");
        var first = asha.post(payments, payment(ravi, "400.50", id, "400.5"));
        assertThat(first.status()).as(first.body()).isEqualTo(201);
        assertThat(first.<String>json("$.amount")).isEqualTo("400.50");
        assertThat(first.<String>json("$.customerName")).isEqualTo("Ravi Stores");
        assertThat(first.<String>json("$.invoices[0].invoiceNumber")).isEqualTo("INV/26-27/0001");
        assertBalance(id, "400.50", "599.50", "PARTLY_PAID");
        pay(id, "599.50");
        assertBalance(id, "1000.00", "0.00", "PAID");
        assertFieldError(asha.post(payments, payment(ravi, "0.01", id, "0.01")), "allocations[0].amount");

        assertThat(asha.get(payments + "?invoiceId=" + id).<List<String>>json("$.payments[*].amount"))
                .containsExactly("599.50", "400.50");
        assertThat(actions()).startsWith("PAYMENT_RECORDED", "PAYMENT_RECORDED", "INVOICE_ISSUED");
        assertThat(events().<String>json("$.events[0].changes.paidInvoices.after"))
                .isEqualTo("INV/26-27/0001: ₹599.50");
    }

    @Test
    void onePaymentCanCoverSeveralInvoices() {
        var first = issued("100");
        var second = issued("50");
        assertThat(asha.post(payments, payment(ravi, "120", second, "50", first, "70")).status()).isEqualTo(201);
        assertBalance(first, "70.00", "30.00", "PARTLY_PAID");
        assertBalance(second, "50.00", "0.00", "PAID");
    }

    @Test
    void refusesAWrongSplitAndSavesNothing() {
        var id = issued("100");
        var draft = create(asha, invoicesOf(shop), invoice(ravi, line("Paper", "1", "100", null)));
        var voided = issued("100");
        asha.post(invoicesOf(shop) + "/" + voided + "/void", voidBody(1, "Mistake"));
        var meera = createContact(asha, shop, customer("Meera"));
        var other = createBusiness(asha, "Other");
        var foreignCustomer = createContact(asha, other, customer("Foreign"));
        var foreign = issued(other, foreignCustomer, "100");

        assertFieldError(asha.post(payments, payment(ravi, "50", id, "49.99")), "amount");
        assertFieldError(asha.post(payments, payment(ravi, "50", id, "50.01")), "amount");
        assertFieldError(asha.post(payments, payment(ravi, "100.01", id, "100.01")), "allocations[0].amount");
        assertFieldError(asha.post(payments, payment(ravi, "20", id, "10", id, "10")), "allocations[1].invoiceId");
        for (var wrong : List.of(draft, voided, foreign, UUID.randomUUID().toString())) {
            assertFieldError(asha.post(payments, payment(ravi, "20", id, "10", wrong, "10")),
                    "allocations[1].invoiceId");
        }
        assertFieldError(asha.post(payments, payment(meera, "10", id, "10")), "allocations[0].invoiceId");
        assertFieldError(asha.post(payments, payment(foreignCustomer, "10", foreign, "10")), "allocations[0].invoiceId");
        assertFieldError(asha.post(payments, payment(ravi, "10")), "allocations");
        assertThat(count("payments")).isZero();
        assertThat(actions()).doesNotContain("PAYMENT_RECORDED");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"'\"10\"', '\"0\"'", "'\"10\"', '\"-1\"'", "'\"10\"', '\"1.001\"'",
            "'\"10\"', '\"1e1\"'", "'\"10\"', null"})
    void refusesWrongAmounts(String from, String to) {
        var body = payment(ravi, "10", issued("100"), "10");
        // The first match is the payment's own amount.
        assertFieldError(asha.post(payments, body.replaceFirst(from, String.valueOf(to))), "amount");
    }

    @Test
    void allowsDatesBeforeTheInvoiceButNotInTheFuture() {
        var id = issued("100");
        var body = payment(ravi, "10", id, "10");
        var tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1).toString();
        assertFieldError(asha.post(payments, body.replace("2026-12-27", tomorrow)), "paidOn");
        assertFieldError(asha.post(payments, body.replace("2026-12-27", "0206-12-27")), "paidOn");
        assertThat(asha.post(payments, body.replace("2026-12-27", "2026-12-01")).status()).isEqualTo(201);
        assertFieldError(asha.post(payments, body.replace("\"UPI\"", "null")), "method");
    }

    @Test
    void anArchivedCustomerCanStillPay() {
        var id = issued("100");
        asha.post(contactsOf(shop) + "/" + ravi + "/archive", "");
        assertThat(asha.post(payments, payment(ravi, "100", id, "100")).status()).isEqualTo(201);
    }

    // Sending a form twice

    @Test
    void theSameKeyRecordsOnePayment() {
        var id = issued("100");
        var key = UUID.randomUUID().toString();
        var first = asha.postWithKey(payments, payment(ravi, "100", id, "100"), key);
        assertThat(first.status()).isEqualTo(201);
        // Written differently, but the same payment. Nothing is owed any more, and it must still succeed.
        var again = asha.postWithKey(payments, payment(ravi, "100.00", id, "100.0"), key);
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.body()).isEqualTo(first.body());

        var different = asha.postWithKey(payments, payment(ravi, "99", id, "99"), key);
        assertThat(different.status()).isEqualTo(409);
        assertThat(different.<String>json("$.code")).isEqualTo("IDEMPOTENCY_KEY_USED");
        assertThat(count("payments")).isEqualTo(1);
        assertThat(actions()).filteredOn("PAYMENT_RECORDED"::equals).hasSize(1);

        reverse(first.json("$.id"));
        assertThat(asha.postWithKey(payments, payment(ravi, "100", id, "100"), key)
                .<String>json("$.reversal.reason")).isEqualTo("Bounced");
        assertThat(asha.postWithKey(payments, payment(ravi, "100", id, "100"), "not-a-key").status()).isEqualTo(400);
    }

    @Test
    void aRefusedPaymentCanBeCorrectedWithTheSameKeyAndBusinessesDoNotShareKeys() {
        var id = issued("100");
        var key = UUID.randomUUID().toString();
        assertFieldError(asha.postWithKey(payments, payment(ravi, "101", id, "101"), key), "allocations[0].amount");
        assertThat(asha.postWithKey(payments, payment(ravi, "100", id, "100"), key).status()).isEqualTo(201);

        var other = createBusiness(asha, "Other");
        var someone = createContact(asha, other, customer("Someone"));
        var body = payment(someone, "5", issued(other, someone, "5"), "5");
        assertThat(asha.postWithKey(paymentsOf(other), body, key).status()).isEqualTo(201);
    }

    @Test
    void sendingTheSameFormManyTimesAtOnceRecordsOnePayment() throws Exception {
        var id = issued("100");
        var key = UUID.randomUUID().toString();
        var body = payment(ravi, "100", id, "100");
        var results = atOnce(IntStream.range(0, 8)
                .<Callable<Browser.Response>>mapToObj(i -> () -> asha.postWithKey(payments, body, key)).toList());
        assertThat(results).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertThat(results.stream().map(Browser.Response::body).distinct()).hasSize(1);
        assertThat(count("payments")).isEqualTo(1);
    }

    @Test
    void oneKeyForDifferentInvoicesAtOnceRecordsOnePayment() throws Exception {
        var key = UUID.randomUUID().toString();
        var bodies = IntStream.range(0, 6).mapToObj(i -> payment(ravi, "10", issued("10"), "10")).toList();
        var results = atOnce(bodies.stream()
                .<Callable<Browser.Response>>map(b -> () -> asha.postWithKey(payments, b, key)).toList());
        assertThat(results.stream().map(Browser.Response::status).sorted())
                .containsExactly(201, 409, 409, 409, 409, 409);
        assertThat(count("payments")).isEqualTo(1);
    }

    // At the same time

    @Test
    void simultaneousPaymentsNeverExceedWhatIsOwed() throws Exception {
        var id = issued("1000");
        var body = payment(ravi, "300", id, "300");
        var results = atOnce(IntStream.range(0, 8)
                .<Callable<Browser.Response>>mapToObj(i -> () -> asha.post(payments, body)).toList());
        assertThat(results.stream().map(Browser.Response::status).sorted())
                .containsExactly(201, 201, 201, 400, 400, 400, 400, 400);
        assertBalance(id, "900.00", "100.00", "PARTLY_PAID");
    }

    @Test
    void paymentsForTheSameInvoicesInAnotherOrderDoNotBlockEachOther() throws Exception {
        var one = issued("100");
        var two = issued("100");
        var results = atOnce(IntStream.range(0, 10).<Callable<Browser.Response>>mapToObj(i -> () -> asha.post(payments,
                i % 2 == 0 ? payment(ravi, "2", one, "1", two, "1") : payment(ravi, "2", two, "1", one, "1"))).toList());
        assertThat(results).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertBalance(one, "10.00", "90.00", "PARTLY_PAID");
    }

    @Test
    void aPaymentAndAVoidAtTheSameTimeNeverBothSucceed() throws Exception {
        for (int i = 0; i < 6; i++) {
            var id = issued("10");
            var results = atOnce(List.of(() -> asha.post(payments, payment(ravi, "10", id, "10")),
                    () -> asha.post(invoicesOf(shop) + "/" + id + "/void", voidBody(1, "Mistake"))));
            assertThat(results.stream().filter(r -> r.status() < 300)).hasSize(1);
        }
    }

    @Test
    void aPaymentNeverWaitsForAnInvoiceOfAnotherBusiness() throws Exception {
        var other = createBusiness(asha, "Other");
        var customer = createContact(asha, other, customer("Foreign"));
        var foreign = issued(other, customer, "100");
        try (var connection = jdbc.getDataSource().getConnection(); var pool = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            connection.createStatement().execute("SELECT id FROM invoices WHERE id = '" + foreign + "' FOR UPDATE");
            var response = pool.submit(() -> asha.post(payments, payment(ravi, "10", foreign, "10")));
            try {
                assertFieldError(response.get(5, TimeUnit.SECONDS), "allocations[0].invoiceId");
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    // Reversing

    @Test
    void reversingKeepsThePaymentAndTheInvoiceIsOwedAgain() {
        var id = issued("100");
        var paid = pay(id, "100");
        var path = payments + "/" + paid + "/reverse";
        assertFieldError(asha.post(path, "{\"reason\": \"  \"}"), "reason");

        var reversed = asha.post(path, "{\"reason\": \" Cheque bounced \"}");
        assertThat(reversed.<String>json("$.reversal.reason")).isEqualTo("Cheque bounced");
        assertThat(reversed.<String>json("$.amount")).isEqualTo("100.00");
        assertBalance(id, "0.00", "100.00", "UNPAID");
        assertThat(asha.get(payments).<List<Object>>json("$.payments")).hasSize(1);
        assertThat(events().<String>json("$.events[0].changes.reversalReason.after")).isEqualTo("Cheque bounced");

        assertThat(asha.post(path, "{\"reason\": \"Again\"}").<String>json("$.code"))
                .isEqualTo("PAYMENT_ALREADY_REVERSED");
        pay(id, "100");
        assertBalance(id, "100.00", "0.00", "PAID");
    }

    @Test
    void onlyOneOfManySimultaneousReversalsWins() throws Exception {
        var paid = pay(issued("100"), "100");
        var results = atOnce(IntStream.range(0, 6).<Callable<Browser.Response>>mapToObj(i -> () ->
                asha.post(payments + "/" + paid + "/reverse", "{\"reason\": \"Bounced\"}")).toList());
        assertThat(results.stream().map(Browser.Response::status).sorted())
                .containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(actions()).filteredOn("PAYMENT_REVERSED"::equals).hasSize(1);
    }

    @Test
    void anInvoiceWithAPaymentCanBeVoidedOnlyAfterTheReversal() {
        var id = issued("100");
        var paid = pay(id, "1");
        var path = invoicesOf(shop) + "/" + id + "/void";
        assertThat(asha.post(path, voidBody(1, "Mistake")).<String>json("$.code")).isEqualTo("INVOICE_HAS_PAYMENTS");
        reverse(paid);
        var voided = asha.post(path, voidBody(1, "Mistake"));
        assertThat(voided.status()).isEqualTo(200);
        assertThat(voided.<Object>json("$.balance")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAYMENT_RECORDED", "PAYMENT_REVERSED"})
    void nothingIsSavedWhenTheActivityLogFails(String action) throws SQLException {
        var id = issued("100");
        var paid = pay(id, "40");
        TestDatabase.execute(postgres, "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> '"
                + action + "') NOT VALID");
        try {
            var response = action.equals("PAYMENT_RECORDED") ? asha.post(payments, payment(ravi, "10", id, "10"))
                    : asha.post(payments + "/" + paid + "/reverse", "{\"reason\": \"Bounced\"}");
            assertThat(response.status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertBalance(id, "40.00", "60.00", "PARTLY_PAID");
        assertThat(count("payment_reversals")).isZero();
    }

    // Lists

    @Test
    void filtersFollowTheBalance() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        create(asha, invoicesOf(shop), invoice(ravi, line("Draft", "1", "1", null)));
        issued("2");
        pay(issued("3"), "1");
        pay(issued("4"), "4");
        issued("0");
        issuedDue("5", today.minusDays(1));
        issuedDue("6", today);
        pay(issuedDue("7", today.minusDays(1)), "7");

        assertThat(totals("DRAFT")).containsExactly("1.00");
        assertThat(totals("ISSUED")).hasSize(7);
        assertThat(totals("OUTSTANDING")).containsExactlyInAnyOrder("2.00", "3.00", "5.00", "6.00");
        assertThat(totals("UNPAID")).containsExactlyInAnyOrder("2.00", "5.00", "6.00");
        assertThat(totals("PARTLY_PAID")).containsExactly("3.00");
        assertThat(totals("PAID")).containsExactlyInAnyOrder("4.00", "0.00", "7.00");
        // Due today is not late yet.
        assertThat(totals("OVERDUE")).contains("5.00").doesNotContain("6.00", "7.00", "0.00");
        assertThat(totals("VOID")).isEmpty();
        assertThat(asha.get(invoicesOf(shop) + "?status=OVERDUE").<List<Boolean>>json("$.invoices[*].balance.overdue"))
                .containsOnly(true);

        var meera = createContact(asha, shop, customer("Meera"));
        issued(shop, meera, "8");
        assertThat(asha.get(invoicesOf(shop) + "?status=OUTSTANDING&customerId=" + meera)
                .<List<String>>json("$.invoices[*].total")).containsExactly("8.00");
    }

    // Database rules

    @Test
    void theDatabaseRefusesWrongLinksAndAnyChange() {
        var id = UUID.fromString(issued("100"));
        var paid = UUID.fromString(pay(id.toString(), "10"));
        var meera = createContact(asha, shop, customer("Meera"));
        var other = createBusiness(asha, "Other");
        var foreignCustomer = createContact(asha, other, customer("Foreign"));
        var insert = "INSERT INTO payment_allocations (organization_id, customer_id, payment_id, invoice_id, amount)"
                + " VALUES (?, ?, ?, ?, 1)";
        var ofMeera = UUID.fromString(issued(shop, meera, "5"));
        var ofOther = UUID.fromString(issued(other, foreignCustomer, "5"));
        assertRefused("fk_payment_allocations_invoice", insert, shop, UUID.fromString(ravi), paid, ofMeera);
        assertRefused("fk_payment_allocations_payment", insert, shop, UUID.fromString(meera), paid, ofMeera);
        assertRefused("fk_payment_allocations_invoice", insert, shop, UUID.fromString(ravi), paid, ofOther);
        assertRefused("fk_payment_allocations_payment", insert, other, UUID.fromString(foreignCustomer), paid, ofOther);

        reverse(paid.toString());
        for (var table : List.of("payments", "payment_allocations", "payment_reversals")) {
            assertRefused("permission denied", "DELETE FROM " + table);
            assertRefused("permission denied", "UPDATE " + table + " SET organization_id = organization_id");
        }
    }

    private String issued(String price) {
        return issued(shop, ravi, price);
    }

    private String issued(UUID organizationId, String customerId, String price) {
        var id = create(asha, invoicesOf(organizationId), invoice(customerId, line("Paper", "1", price, null)));
        assertThat(issue(asha, organizationId, id, total(price)).status()).isEqualTo(200);
        return id;
    }

    private String issuedDue(String price, LocalDate due) {
        // An invoice cannot be due before its own date, so these go into the previous financial year.
        var body = invoice(ravi, line("Paper", "1", price, null)).replace("2026-12-27", "2026-03-31");
        var id = create(asha, invoicesOf(shop), body.replace("2027-01-26", due.toString()));
        assertThat(issue(asha, shop, id, total(price)).status()).isEqualTo(200);
        return id;
    }

    private static String total(String price) {
        return new BigDecimal(price).setScale(2).toString();
    }

    private String pay(String invoiceId, String amount) {
        return create(asha, payments, payment(ravi, amount, invoiceId, amount));
    }

    private void reverse(String paymentId) {
        assertThat(asha.post(payments + "/" + paymentId + "/reverse", "{\"reason\": \"Bounced\"}").status())
                .isEqualTo(200);
    }

    private static List<Browser.Response> atOnce(List<Callable<Browser.Response>> tasks) throws Exception {
        try (var pool = Executors.newFixedThreadPool(tasks.size())) {
            return pool.invokeAll(tasks).stream().map(f -> f.resultNow()).toList();
        }
    }

    private void assertBalance(String invoiceId, String received, String outstanding, String status) {
        assertThat(asha.get(invoicesOf(shop) + "/" + invoiceId).<Map<String, Object>>json("$.balance"))
                .containsEntry("received", received).containsEntry("outstanding", outstanding)
                .containsEntry("status", status);
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }

    private void assertRefused(String message, String sql, Object... arguments) {
        assertThatThrownBy(() -> jdbc.update(sql, arguments)).as(sql).hasMessageContaining(message);
    }

    private List<String> totals(String status) {
        return asha.get(invoicesOf(shop) + "?status=" + status).json("$.invoices[*].total");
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
