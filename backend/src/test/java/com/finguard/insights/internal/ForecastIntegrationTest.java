package com.finguard.insights.internal;

import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.link;
import static com.finguard.expenses.ExpenseApi.paidOn;
import static com.finguard.expenses.ExpenseApi.recurring;
import static com.finguard.expenses.ExpenseApi.recurringOf;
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
import com.finguard.insights.internal.AlertIntegrationTest.ChosenClock;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The facts behind the forecast, from real records. CashForecastTest covers the calculation itself. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AlertIntegrationTest.ChosenTime.class})
class ForecastIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    ChosenClock clock;

    private Browser asha;
    private UUID shop;
    private String expenses;
    private String rent;

    @BeforeEach
    void setUp() throws SQLException {
        clock.now = Instant.parse("2026-12-28T06:30:00Z");
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        expenses = expensesOf(shop);
        rent = categoryId(asha, shop, "Rent");
    }

    @Test
    void anEmptyBusinessHasAForecastWithoutAPosition() {
        var forecast = forecast();
        assertThat(forecast.<String>json("$.asOf")).isEqualTo("2026-12-28");
        assertThat(forecast.<Object>json("$.cash")).isNull();
        assertThat(forecast.<Object>json("$.lowest")).isNull();
        assertThat(forecast.<Integer>json("$.usualMonths")).isZero();
        assertThat(column("net")).hasSize(13).containsOnly("0.00");
        assertThat(forecast.<List<Object>>json("$.weeks[*].position")).containsOnlyNulls();
    }

    @Test
    void startingCashAddsWhatMovedAfterTheDateOfTheBalance() {
        var ravi = createContact(asha, shop, customer("Ravi"));
        var invoiceId = issued(ravi, "1000", "2026-12-01", "2027-01-20");
        pay(ravi, invoiceId, "100", "2026-12-10");
        pay(ravi, invoiceId, "50", "2026-12-11");
        var bounced = pay(ravi, invoiceId, "300", "2026-12-12");
        change("post", paymentsOf(shop) + "/" + bounced + "/reverse", "{\"reason\": \"Bounced\"}");
        spend("On the day", "10", "2026-12-10");
        spend("After", "20.25", "2026-12-28");
        var wrong = spend("Reopened", "400", "2026-12-20");
        change("post", expenses + "/" + wrong + "/reopen", correction(0, "Mistake"));
        change("post", expenses + "/" + wrong + "/void", correction(1, "Mistake"));
        balance("2026-12-01", "1");
        balance("2026-12-10", "5000");

        // The payments of 10 December are already in a balance at the end of that day.
        assertThat(forecast().<Map<String, String>>json("$.cash")).containsExactlyInAnyOrderEntriesOf(Map.of(
                "balanceOn", "2026-12-10", "balance", "5000.00", "received", "50.00", "paid", "20.25", "now",
                "5029.75"));
        // What is still owed: 1,000 − 100 − 50, due in week 4.
        assertThat(column("incoming")).startsWith("0.00", "0.00", "0.00", "850.00", "0.00");
        assertThat(column("position")).startsWith("5029.75").endsWith("5879.75");
        assertThat(forecast().<String>json("$.lowest.weekTo")).isEqualTo("2027-01-03");
        assertThat(forecast().<Boolean>json("$.lowest.belowZero")).isFalse();
    }

    @Test
    void aBillItsScheduleAndItsHistoryAreNeverCountedTwice() {
        var id = create(asha, recurringOf(shop), recurring(rent, "Shop rent", "25000", "MONTHLY", "2027-01-05"));
        assertThat(column("recurring")).containsExactly("0.00", "25000.00", "0.00", "0.00", "0.00", "25000.00",
                "0.00", "0.00", "0.00", "25000.00", "0.00", "0.00", "0.00");

        // January's bill exists, so its schedule is skipped. It counts once, with its own amount.
        var bill = create(asha, expenses, bill("January", "25500", "2027-01-05"));
        assertThat(asha.put(expenses + "/" + bill + "/recurring?version=0", link(id, null)).status()).isEqualTo(200);
        assertThat(column("recurring").subList(0, 6)).containsExactly("0.00", "0.00", "0.00", "0.00", "0.00",
                "25000.00");
        assertThat(column("knownBills")).startsWith("0.00", "25500.00", "0.00");

        // Paid early: it is gone from the forecast, and the schedule does not come back.
        change("post", expenses + "/" + bill + "/mark-paid", "{\"version\": 1, \"payment\": %s}"
                .formatted(paidOn("2026-12-28")));
        assertThat(column("recurring").subList(0, 6)).containsExactly("0.00", "0.00", "0.00", "0.00", "0.00",
                "25000.00");
        assertThat(column("knownBills")).containsOnly("0.00");

        // Voided: January is planned again.
        change("post", expenses + "/" + bill + "/reopen", correction(2, "Mistake"));
        change("post", expenses + "/" + bill + "/void", correction(3, "Mistake"));
        assertThat(column("recurring")).startsWith("0.00", "25000.00");
        assertThat(column("knownBills")).containsOnly("0.00");
    }

    @Test
    void linkedBillsAreNotPartOfTheUsualSpending() {
        var id = create(asha, recurringOf(shop), recurring(rent, "Shop rent", "25000", "MONTHLY", "2027-01-05"));
        for (var month : List.of("09", "10", "11")) {
            spend("Repairs", "300", "2026-" + month + "-20");
            var bill = spend("Rent", "25000", "2026-" + month + "-05");
            if (month.equals("09")) {
                assertThat(usual()).isEmpty();
            }
            change("put", expenses + "/" + bill + "/recurring?version=0", link(id, null));
        }
        assertThat(forecast().<Integer>json("$.usualMonths")).isEqualTo(3);
        assertThat(usual()).containsExactly(Map.of("categoryName", "Rent", "perMonth", "300.00"));
        // February is weeks 6 to 9.
        assertThat(column("estimated").subList(5, 9)).containsOnly("75.00");
    }

    @Test
    void aPassedDateWithoutABillCountsInTheFirstWeekAndIsNamed() {
        var id = create(asha, recurringOf(shop), recurring(rent, "Shop rent", "100", "MONTHLY", "2026-11-05"));
        assertThat(column("recurring")).startsWith("200.00", "100.00");
        assertThat(forecast().<List<String>>json("$.missedExpenses[*].dueOn"))
                .containsExactly("2026-11-05", "2026-12-05");
        var paid = spend("November", "100", "2026-11-05");
        change("put", expenses + "/" + paid + "/recurring?version=0", link(id, null));
        assertThat(forecast().<List<String>>json("$.missedExpenses[*].dueOn")).containsExactly("2026-12-05");
        // An ended one has nothing more to pay, but what it missed stays.
        change("put", recurringOf(shop) + "/" + id + "?version=0", recurring(rent, "Shop rent", "100", "MONTHLY",
                "2026-11-05").replace("\"endsOn\": null", "\"endsOn\": \"2026-12-31\""));
        assertThat(column("recurring")).startsWith("100.00", "0.00").endsWith("0.00");
    }

    @Test
    void overdueInvoicesAreListedButNotCountedFromMidnightInIndia() {
        var ravi = createContact(asha, shop, customer("Ravi"));
        issued(ravi, "700", "2026-12-01", "2026-12-28");
        var voided = issued(ravi, "900", "2026-12-01", "2026-12-28");
        change("post", invoicesOf(shop) + "/" + voided + "/void", voidBody(1, "Mistake"));
        clock.now = Instant.parse("2026-12-28T18:29:59Z");
        assertThat(column("incoming")).startsWith("700.00", "0.00");
        assertThat(column("incomingIfLater")).startsWith("0.00", "0.00", "700.00");
        assertThat(forecast().<String>json("$.overdueTotal")).isEqualTo("0.00");
        assertThat(forecast().<List<String>>json("$.expectedInvoices[*].basis")).containsExactly("DUE_DATE");
        clock.now = Instant.parse("2026-12-28T18:30:00Z");
        assertThat(column("incoming")).containsOnly("0.00");
        assertThat(forecast().<String>json("$.overdueTotal")).isEqualTo("700.00");
        assertThat(forecast().<List<String>>json("$.overdueInvoices[*].customerName")).containsExactly("Ravi");
    }

    @Test
    void aCustomersOwnDelayIsUsed() {
        var ravi = createContact(asha, shop, customer("Ravi"));
        for (var date : List.of("2026-11-06", "2026-11-09", "2026-11-30")) {
            pay(ravi, issued(ravi, "100", "2026-10-01", "2026-11-01"), "100", date);
        }
        issued(ravi, "1000", "2026-12-01", "2027-01-01");
        assertThat(forecast().<List<Map<String, Object>>>json("$.expectedInvoices")).singleElement()
                .satisfies(i -> assertThat(i).containsEntry("expectedOn", "2027-01-09").containsEntry("delayDays", 8)
                        .containsEntry("basis", "CUSTOMER"));
        assertThat(column("incoming")).startsWith("0.00", "1000.00");
    }

    /**
     * Fails at once when a step of a test did not work. A second passes first, because paying and reopening raise the
     * version of an expense by changing its time.
     */
    private void change(String method, String path, String body) {
        clock.now = clock.now.plusSeconds(1);
        var response = method.equals("put") ? asha.put(path, body) : asha.post(path, body);
        assertThat(response.status()).as(path + " " + response.body()).isEqualTo(200);
    }

    private Browser.Response forecast() {
        var response = asha.get(ORGANIZATIONS + "/" + shop + "/forecast");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    private List<String> column(String name) {
        return forecast().json("$.weeks[*]." + name);
    }

    private List<Map<String, String>> usual() {
        return forecast().json("$.usualSpending");
    }

    private void balance(String date, String amount) {
        create(asha, ORGANIZATIONS + "/" + shop + "/cash-balances",
                "{\"balanceOn\": \"%s\", \"amount\": \"%s\"}".formatted(date, amount));
    }

    private String bill(String description, String amount, String dueDate) {
        return expense(rent, description, amount, null).replace("2026-12-15", dueDate);
    }

    /** Dated, due and paid on one day. */
    private String spend(String description, String amount, String date) {
        return create(asha, expenses, expense(rent, description, amount, paidOn(date))
                .replace("\"expenseDate\": \"2026-12-01\"", "\"expenseDate\": \"" + date + "\"")
                .replace("\"dueDate\": \"2026-12-15\"", "\"dueDate\": \"" + date + "\""));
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
}
