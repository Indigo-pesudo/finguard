package com.finguard.insights.internal;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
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

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Checks invented records through the real API, on a day that the test chooses. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AlertIntegrationTest.ChosenTime.class})
class AlertIntegrationTest {

    private static final Instant NOON = Instant.parse("2026-12-28T06:30:00Z");

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    ChosenClock clock;

    @Autowired
    DailyAlertCheck dailyCheck;

    private Browser asha;
    private UUID shop;

    @BeforeEach
    void setUp() throws SQLException {
        clock.now = NOON;
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
    }

    @Test
    void anEmptyBusinessHasNoAlerts() {
        assertThat(alerts("OPEN").<Object>json("$.lastCheckedAt")).isNull();
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).isEmpty();
        assertThat(alerts("OPEN").<String>json("$.lastCheckedAt")).isEqualTo("2026-12-28T06:30:00Z");
    }

    @Test
    void findsExactlyWhatWasHiddenInTheRecordsAndOnlyOnce() {
        recordEverything();
        var expected = List.of(
                "“Flight” for ₹9,000 is 9× your usual ₹1,000 Travel expense, based on 8 earlier expenses.",
                "Marketing spending in November 2026 was ₹20,000, which is 100% above your usual ₹10,000 a month, "
                        + "based on 3 earlier months.",
                "“Paper” on 1 Dec 2026 and “Paper again” on 4 Dec 2026 are both ₹700 to Paper Mart. "
                        + "One of them may be a duplicate.",
                "Invoice INV/26-27/0004 to Ravi was due on 27 Dec 2026, and ₹300 is still owed.",
                "Ravi paid 3 of their last 3 paid invoices more than 7 days late.");

        assertThat(check()).containsExactly(5, 0);
        assertThat(messages("OPEN")).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(messages("RESOLVED")).isEmpty();
    }

    @Test
    void checksAtTheSameTimeAddNothingTwice() {
        recordEverything();
        var raised = Stream.generate(() -> CompletableFuture.supplyAsync(() -> check().getFirst())).limit(4).toList()
                .stream().map(CompletableFuture::join).toList();
        assertThat(raised).containsExactlyInAnyOrder(5, 0, 0, 0);
        assertThat(messages("OPEN")).hasSize(5);
    }

    @Test
    void anInvoiceIsOverdueFromMidnightInIndia() {
        issued(createContact(asha, shop, customer("Ravi")), "100", "2026-12-01", "2026-12-28");
        clock.now = Instant.parse("2026-12-28T18:29:59Z");
        assertThat(check()).containsExactly(0, 0);
        clock.now = Instant.parse("2026-12-28T18:30:00Z");
        assertThat(check()).containsExactly(1, 0);
    }

    @Test
    void anAlertFollowsItsInvoice() {
        var ravi = createContact(asha, shop, customer("Ravi"));
        var invoiceId = issued(ravi, "1000", "2026-12-01", "2026-12-10");
        check();
        pay(ravi, invoiceId, "400", "2026-12-20");
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).singleElement().asString().contains("₹600 is still owed");

        var last = pay(ravi, invoiceId, "600", "2026-12-21");
        assertThat(check()).containsExactly(0, 1);
        assertThat(messages("OPEN")).isEmpty();
        assertThat(messages("RESOLVED")).hasSize(1);

        assertThat(asha.post(paymentsOf(shop) + "/" + last + "/reverse", "{\"reason\": \"Bounced\"}").status())
                .isEqualTo(200);
        assertThat(check()).containsExactly(1, 0);
        assertThat(messages("RESOLVED")).isEmpty();

        assertThat(asha.post(paymentsOf(shop) + "/" + firstPayment(invoiceId) + "/reverse",
                "{\"reason\": \"Bounced\"}").status()).isEqualTo(200);
        assertThat(asha.post(invoicesOf(shop) + "/" + invoiceId + "/void", voidBody(1, "Mistake")).status())
                .isEqualTo(200);
        assertThat(check()).containsExactly(0, 1);
    }

    @Test
    void aDismissedAlertStaysDismissedUntilTheExpenseChanges() {
        for (int i = 0; i < 8; i++) {
            spend("Travel", "Taxi", "1000", "2026-11-0" + (i + 1), null);
        }
        var flight = spend("Travel", "Flight", "9000", "2026-12-20", null);
        check();
        var alertId = alerts("OPEN").<String>json("$.alerts[0].id");
        var dismissed = asha.post(alertsOf() + "/" + alertId + "/dismiss", "");
        assertThat(dismissed.status()).isEqualTo(200);
        assertThat(dismissed.<String>json("$.status")).isEqualTo("DISMISSED");
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).isEmpty();
        var again = asha.post(alertsOf() + "/" + alertId + "/dismiss", "");
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.<String>json("$.code")).isEqualTo("ALERT_NOT_OPEN");

        var events = asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
        assertThat(events.<String>json("$.events[0].action")).isEqualTo("ALERT_DISMISSED");
        assertThat(events.<String>json("$.events[0].changes.alert.after")).startsWith("“Flight” for ₹9,000");
        assertThat(events.<List<String>>json("$.events[?(@.action == 'ALERT_DISMISSED')].id")).hasSize(1);

        var changed = expense(categoryId(asha, shop, "Travel"), "Flight", "19000", null)
                .replace("2026-12-01", "2026-12-20").replace("2026-12-15", "2026-12-20");
        assertThat(asha.put(expensesOf(shop) + "/" + flight + "?version=0", changed).status()).isEqualTo(200);
        assertThat(check()).containsExactly(1, 0);
        assertThat(messages("OPEN")).singleElement().asString().startsWith("“Flight” for ₹19,000");
        assertThat(messages("DISMISSED")).hasSize(1);
    }

    @Test
    void ageAloneNeitherRaisesNorResolvesAnAlert() {
        var vendor = createContact(asha, shop, vendor("Paper Mart"));
        // Dated 91 days before the first check, so this pair is never reported.
        spend("Rent", "Old", "50", "2026-09-28", vendor);
        spend("Rent", "Old", "50", "2026-09-28", vendor);
        spend("Rent", "New", "70", "2026-12-01", vendor);
        var copy = spend("Rent", "New", "70", "2026-12-01", vendor);
        assertThat(check()).containsExactly(1, 0);
        clock.now = Instant.parse("2027-06-01T06:30:00Z");
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).hasSize(1);
        assertThat(asha.post(expensesOf(shop) + "/" + copy + "/void", correction(0, "Entered twice")).status())
                .isEqualTo(200);
        assertThat(check()).containsExactly(0, 1);
    }

    @Test
    void refusesAnUnknownStatusOrPage() {
        assertThat(alerts("SECRET").status()).isEqualTo(400);
        assertThat(alerts("OPEN&page=-1").status()).isEqualTo(400);
    }

    @Test
    void everyBusinessIsCheckedOncePerDayInIndia() {
        var other = createBusiness(asha, "Second shop");
        issued(createContact(asha, shop, customer("Ravi")), "100", "2026-12-01", "2026-12-28");
        dailyCheck.run();
        assertThat(lastChecked(shop)).isEqualTo("2026-12-28T06:30:00Z");
        assertThat(lastChecked(other)).isEqualTo("2026-12-28T06:30:00Z");

        // One second before midnight in India, it is still the same day.
        clock.now = Instant.parse("2026-12-28T18:29:59Z");
        dailyCheck.run();
        assertThat(lastChecked(shop)).isEqualTo("2026-12-28T06:30:00Z");
        assertThat(messages("OPEN")).isEmpty();

        clock.now = Instant.parse("2026-12-28T18:30:00Z");
        dailyCheck.run();
        assertThat(lastChecked(shop)).isEqualTo("2026-12-28T18:30:00Z");
        assertThat(lastChecked(other)).isEqualTo("2026-12-28T18:30:00Z");
        assertThat(messages("OPEN")).hasSize(1);
        assertThat(alerts("DISMISSED").<Integer>json("$.openCount")).isEqualTo(1);
    }

    @Test
    void newLimitsApplyAtOnceAndAreInTheActivityLog() {
        recordEverything();
        check();
        assertThat(asha.get(alertsOf() + "/limits").body()).contains("\"largeMultiple\":\"2\"")
                .contains("\"increaseMinAmount\":\"5000.00\"");
        // The flight was 9 times the usual amount, and the next pair of expenses was 4 days apart.
        assertThat(saveLimits(0, "9", "3", "5", "4").status()).isEqualTo(200);
        assertThat(messages("OPEN")).hasSize(5).noneMatch(m -> m.contains("Flight")).anyMatch(m -> m.contains("Ink"));
        var event = asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
        assertThat(event.<String>json("$.events[0].action")).isEqualTo("ALERT_LIMITS_UPDATED");
        assertThat(event.<Map<String, Object>>json("$.events[0].changes"))
                .containsOnlyKeys("largeMultiple", "duplicateDays");

        assertThat(saveLimits(0, "3", "3", "5", "4").<String>json("$.code")).isEqualTo("CHANGED_BY_SOMEONE_ELSE");
        // Saving the same limits again changes nothing.
        assertThat(saveLimits(1, "9.00", "3", "5", "4").<Integer>json("$.version")).isEqualTo(1);
        assertThat(saveLimits(1, "2", "3", "5", "3").<Integer>json("$.version")).isEqualTo(2);
        assertThat(messages("OPEN")).anyMatch(m -> m.contains("Flight")).noneMatch(m -> m.contains("Ink"));
    }

    @Test
    void refusesWrongLimits() {
        for (var wrong : List.of("", "1", "1.001", "-2", "101", "two", "1e1")) {
            assertThat(errors(saveLimits(0, wrong, "3", "5", "3"))).as(wrong).containsOnlyKeys("largeMultiple");
        }
        assertThat(errors(saveLimits(0, "2", "6", "5", "3"))).containsOnlyKeys("delayMinLate");
        assertThat(errors(saveLimits(0, "2", "0", "5", "3"))).containsOnlyKeys("delayMinLate");
        assertThat(errors(saveLimits(0, "2", "3", "21", "3"))).containsOnlyKeys("delayInvoices");
        assertThat(errors(saveLimits(0, "2", "3", "5", "32"))).containsOnlyKeys("duplicateDays");
        assertThat(errors(asha.put(alertsOf() + "/limits?version=0", "{}"))).containsOnlyKeys("largeMultiple");
        // The outermost allowed values also satisfy the database.
        assertThat(saveLimits(0, "1.01", "1", "1", "0").status()).isEqualTo(200);
        assertThat(saveLimits(1, "100", "20", "20", "31").status()).isEqualTo(200);
    }

    private Browser.Response saveLimits(int version, String largeMultiple, String minLate, String invoices,
            String duplicateDays) {
        return asha.put(alertsOf() + "/limits?version=" + version, """
                {"largeMultiple": "%s", "largeMinHistory": "8", "increasePercentage": "50",
                 "increaseMinAmount": "5000", "delayMinLate": "%s", "delayInvoices": "%s", "delayDays": "7",
                 "duplicateDays": "%s"}""".formatted(largeMultiple, minLate, invoices, duplicateDays));
    }

    private static Map<String, String> errors(Browser.Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        return response.json("$.errors");
    }

    private String lastChecked(UUID business) {
        return asha.get(ORGANIZATIONS + "/" + business + "/alerts").json("$.lastCheckedAt");
    }

    private void recordEverything() {
        // Large expense: ₹1,000 is usual. The void one does not count.
        for (int i = 0; i < 8; i++) {
            spend("Travel", "Taxi", "1000", "2026-11-0" + (i + 1), null);
        }
        spend("Travel", "Flight", "9000", "2026-12-20", null);
        var mistake = spend("Travel", "Typing mistake", "90000", "2026-12-21", null);
        assertThat(asha.post(expensesOf(shop) + "/" + mistake + "/void", correction(0, "Mistake")).status())
                .isEqualTo(200);
        // Spending increase: ₹10,000 a month is usual. December is not complete.
        for (var month : List.of("08", "09", "10", "11")) {
            spend("Marketing", "Adverts", "10000", "2026-" + month + "-15", null);
        }
        spend("Marketing", "Festival", "10000", "2026-11-20", null);
        spend("Marketing", "Adverts", "15000", "2026-12-15", null);
        // Possible duplicate: 3 days apart. The next pair is 4 days apart.
        var vendor = createContact(asha, shop, vendor("Paper Mart"));
        spend("Office supplies", "Paper", "700", "2026-12-01", vendor);
        spend("Office supplies", "Paper again", "700", "2026-12-04", vendor);
        spend("Office supplies", "Ink", "800", "2026-12-01", vendor);
        spend("Office supplies", "Ink", "800", "2026-12-05", vendor);
        // Repeated delay: three invoices, each paid 8 days late.
        var ravi = createContact(asha, shop, customer("Ravi"));
        for (int i = 0; i < 3; i++) {
            pay(ravi, issued(ravi, "100", "2026-10-01", "2026-11-01"), "100", "2026-11-09");
        }
        // Overdue since yesterday, and one that is due today.
        pay(ravi, issued(ravi, "500", "2026-12-01", "2026-12-27"), "200", "2026-12-10");
        issued(ravi, "600", "2026-12-01", "2026-12-28");
        // Paid 7 days late is not a delay.
        var meera = createContact(asha, shop, customer("Meera"));
        for (int i = 0; i < 3; i++) {
            pay(meera, issued(meera, "100", "2026-12-01", "2026-12-02"), "100", "2026-12-09");
        }
    }

    private String alertsOf() {
        return ORGANIZATIONS + "/" + shop + "/alerts";
    }

    private Browser.Response alerts(String status) {
        return asha.get(alertsOf() + "?status=" + status);
    }

    private List<String> messages(String status) {
        return alerts(status).json("$.alerts[*].message");
    }

    /** How many alerts were raised and resolved. */
    private List<Integer> check() {
        var response = asha.post(alertsOf() + "/check", "");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return List.of(response.json("$.raised"), response.json("$.resolved"));
    }

    private String spend(String category, String description, String amount, String date, String vendorId) {
        var json = expense(categoryId(asha, shop, category), description, amount, null)
                .replace("2026-12-01", date).replace("2026-12-15", date);
        return create(asha, expensesOf(shop),
                vendorId == null ? json : json.replace("\"vendorId\": null", "\"vendorId\": \"" + vendorId + "\""));
    }

    private String issued(String customerId, String price, String date, String dueDate) {
        var id = create(asha, invoicesOf(shop), invoice(customerId, line("Paper", "1", price, null))
                .replace("2026-12-27", date).replace("2027-01-26", dueDate));
        var issued = issue(asha, shop, id, new BigDecimal(price).setScale(2).toString());
        assertThat(issued.status()).as(issued.body()).isEqualTo(200);
        return id;
    }

    private String pay(String customerId, String invoiceId, String amount, String date) {
        return create(asha, paymentsOf(shop),
                payment(customerId, amount, invoiceId, amount).replace("2026-12-27", date));
    }

    private String firstPayment(String invoiceId) {
        return asha.get(paymentsOf(shop) + "?invoiceId=" + invoiceId)
                .<List<String>>json("$.payments[?(@.amount == '400.00')].id").getFirst();
    }

    private static String vendor(String name) {
        return contact(name, false, true, "27", null);
    }

    static class ChosenClock extends Clock {

        private volatile Instant now = NOON;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ChosenTime {

        @Bean
        @Primary
        ChosenClock chosenClock() {
            return new ChosenClock();
        }
    }
}
