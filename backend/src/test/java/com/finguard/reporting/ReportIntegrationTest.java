package com.finguard.reporting;

import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.markPaid;
import static com.finguard.expenses.ExpenseApi.paidOn;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Every expected figure was added up by hand from the records in {@link #recordEverything}. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReportIntegrationTest {

    private static final String NOVEMBER = "?from=2026-11-01&to=2026-11-30";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    private Browser asha;
    private UUID shop;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
    }

    @Test
    void anEmptyBusinessShowsZeros() {
        assertThat(summary(NOVEMBER)).containsEntry("moneyIn", "0.00").containsEntry("moneyOut", "0.00")
                .containsEntry("difference", "0.00").containsEntry("owedToYou", "0.00")
                .containsEntry("owedToYouOverdue", "0.00").containsEntry("youOwe", "0.00")
                .containsEntry("youOweOverdue", "0.00").containsEntry("asOf", TODAY.toString());
        assertThat(report("/receivables-aging").<Map<String, String>>json("$.total")).hasSize(6)
                .allSatisfy((bucket, amount) -> assertThat(amount).isEqualTo("0.00"));
        assertThat(report("/spending" + NOVEMBER).<String>json("$.total")).isEqualTo("0.00");
        assertThat(report("/corrections" + NOVEMBER).<List<Object>>json("$.corrections")).isEmpty();
    }

    @Test
    void theSummaryMatchesTheHandCalculation() {
        recordEverything(shop, "");
        // In: 250 + 500. Out: 12000.50 + 300 + 40. The reversed 400 and the first 40 do not count.
        assertThat(summary(NOVEMBER)).containsEntry("moneyIn", "750.00").containsEntry("moneyOut", "12340.50")
                .containsEntry("difference", "-11590.50")
                // 1750.30 + 260.00, and without the 850.10 that is not due yet.
                .containsEntry("owedToYou", "2010.30").containsEntry("owedToYouOverdue", "1160.20")
                .containsEntry("youOwe", "1100.00").containsEntry("youOweOverdue", "500.00");
        // Only the payments of 1 December: 40 in and 99.50 out. What is owed today stays the same.
        assertThat(summary("?from=2026-12-01&to=2026-12-01")).containsEntry("moneyIn", "40.00")
                .containsEntry("moneyOut", "99.50").containsEntry("difference", "-59.50")
                .containsEntry("owedToYou", "2010.30");
    }

    @Test
    void theAgingReportMatchesTheHandCalculation() {
        recordEverything(shop, "");
        var aging = report("/receivables-aging");
        assertThat(aging.<List<String>>json("$.customers[*].customerName")).containsExactly("Ravi", "Meera");
        assertThat(aging.<Map<String, String>>json("$.customers[0].amounts")).isEqualTo(Map.of("notDue", "850.10",
                "days1To30", "500.20", "days31To60", "400.00", "days61To90", "0.00", "over90", "0.00",
                "total", "1750.30"));
        assertThat(aging.<Map<String, String>>json("$.customers[1].amounts")).isEqualTo(Map.of("notDue", "0.00",
                "days1To30", "0.00", "days31To60", "50.00", "days61To90", "130.00", "over90", "80.00",
                "total", "260.00"));
        assertThat(aging.<Map<String, String>>json("$.total")).isEqualTo(Map.of("notDue", "850.10",
                "days1To30", "500.20", "days31To60", "450.00", "days61To90", "130.00", "over90", "80.00",
                "total", "2010.30"));
    }

    @Test
    void spendingUsesTheExpenseDate() {
        recordEverything(shop, "");
        var spending = report("/spending" + NOVEMBER);
        assertThat(spending.<List<String>>json("$.categories[*].categoryName"))
                .containsExactly("Rent", "Salaries", "Travel", "Other");
        assertThat(spending.<List<String>>json("$.categories[*].amount"))
                .containsExactly("1100.00", "300.00", "99.50", "40.00");
        assertThat(spending.<String>json("$.total")).isEqualTo("1539.50");
        assertThat(report("/spending?from=2026-10-31&to=2026-10-31").<String>json("$.total")).isEqualTo("12000.50");
    }

    @Test
    void correctionsExplainWhatNoLongerCounts() {
        recordEverything(shop, "");
        var corrections = report("/corrections" + NOVEMBER);
        assertThat(corrections.<List<String>>json("$.corrections[*].type"))
                .containsExactly("EXPENSE_PAYMENT", "CUSTOMER_PAYMENT");
        assertThat(corrections.<Map<String, Object>>json("$.corrections[0]")).containsEntry("name", "Tea")
                .containsEntry("amount", "40.00").containsEntry("paidOn", "2026-11-05")
                .containsEntry("reason", "Wrong date");
        assertThat(corrections.<Map<String, Object>>json("$.corrections[1]")).containsEntry("name", "Ravi")
                .containsEntry("amount", "400.00").containsEntry("paidOn", "2026-11-15")
                .containsEntry("reason", "Bounced");
        assertThat(asha.get(expensesOf(shop) + "/" + corrections.json("$.corrections[0].recordId")).status())
                .isEqualTo(200);
        assertThat(asha.get(paymentsOf(shop) + "/" + corrections.json("$.corrections[1].recordId")).status())
                .isEqualTo(200);
        assertThat(report("/corrections?from=2026-12-01&to=2026-12-31").<List<Object>>json("$.corrections")).isEmpty();
    }

    @Test
    void reportsAgreeWithTheLists() {
        recordEverything(shop, "");
        var summary = summary(NOVEMBER);
        assertThat(summary.get("owedToYou")).isEqualTo(sum(asha.get(invoicesOf(shop) + "?status=OUTSTANDING")
                .json("$.invoices[*].balance.outstanding")));
        assertThat(summary.get("owedToYouOverdue")).isEqualTo(sum(asha.get(invoicesOf(shop) + "?status=OVERDUE")
                .json("$.invoices[*].balance.outstanding")));
        assertThat(summary.get("youOwe")).isEqualTo(sum(asha.get(expensesOf(shop) + "?status=UNPAID")
                .json("$.expenses[*].amount")));
        assertThat(summary.get("youOweOverdue")).isEqualTo(sum(asha.get(expensesOf(shop) + "?status=OVERDUE")
                .json("$.expenses[*].amount")));
    }

    @Test
    void anotherBusinessOfTheSameOwnerChangesNothing() {
        recordEverything(shop, "");
        var paths = List.of("/summary" + NOVEMBER, "/receivables-aging", "/spending" + NOVEMBER,
                "/corrections" + NOVEMBER);
        var before = paths.stream().map(path -> report(path).body()).toList();
        recordEverything(createBusiness(asha, "Other"), "Other ");
        assertThat(paths.stream().map(path -> report(path).body()).toList()).isEqualTo(before);
    }

    @Test
    void listsFiftyCorrectionsAtATime() {
        var rent = categoryId(asha, shop, "Rent");
        for (int i = 1; i <= 51; i++) {
            var id = create(asha, expensesOf(shop), expense(rent, "No " + i, "1", paidOn("2026-11-05")));
            asha.post(expensesOf(shop) + "/" + id + "/reopen", correction(0, "Mistake"));
        }
        var first = report("/corrections" + NOVEMBER);
        assertThat(first.<List<String>>json("$.corrections[*].name")).hasSize(50).startsWith("No 51");
        assertThat(first.<Boolean>json("$.hasMore")).isTrue();
        var second = report("/corrections" + NOVEMBER + "&page=1");
        assertThat(second.<List<String>>json("$.corrections[*].name")).containsExactly("No 1");
        assertThat(second.<Boolean>json("$.hasMore")).isFalse();
    }

    @Test
    void refusesAWrongPeriod() {
        for (var report : List.of("/summary", "/spending", "/corrections")) {
            assertThat(errors(report + "?from=2026-11-30&to=2026-11-01")).containsOnlyKeys("to");
            assertThat(errors(report + "?from=0206-11-01&to=2026-11-30")).containsOnlyKeys("from");
            assertThat(report(report).status()).isEqualTo(400);
            assertThat(report(report + "?from=yesterday&to=2026-11-30").status()).isEqualTo(400);
        }
    }

    private void recordEverything(UUID business, String prefix) {
        var ravi = createContact(asha, business, customer(prefix + "Ravi"));
        var meera = createContact(asha, business, customer(prefix + "Meera"));
        // Invoices of Ravi: 750 is left of the first, which is not due yet. Due today is not late either.
        pay(business, ravi, issued(business, ravi, "1000", 10), "250", "2026-11-01");
        issued(business, ravi, "100.10", 0);
        issued(business, ravi, "200.20", -1);
        issued(business, ravi, "300", -30);
        var bounced = pay(business, ravi, issued(business, ravi, "400", -31), "400", "2026-11-15");
        assertThat(asha.post(paymentsOf(business) + "/" + bounced + "/reverse", "{\"reason\": \"Bounced\"}").status())
                .isEqualTo(200);
        // Invoices of Meera, on both sides of each limit.
        issued(business, meera, "50", -60);
        issued(business, meera, "60", -61);
        issued(business, meera, "70", -90);
        issued(business, meera, "80", -91);
        // Paid, void and draft: nothing is owed.
        pay(business, meera, issued(business, meera, "500", -5), "500", "2026-11-30");
        pay(business, meera, issued(business, meera, "40", -5), "40", "2026-12-01");
        var voided = issued(business, meera, "999", -5);
        asha.post(invoicesOf(business) + "/" + voided + "/void", voidBody(1, "Mistake"));
        create(asha, invoicesOf(business), invoice(meera, line("Draft", "1", "888", null)));

        spend(business, "Rent", "October rent", "12000.50", "2026-10-31", "2026-11-01");
        spend(business, "Travel", "Train", "99.50", "2026-11-30", "2026-12-01");
        spend(business, "Salaries", "Salary", "300", "2026-11-10", "2026-11-30");
        var tea = expensesOf(business) + "/" + spend(business, "Other", "Tea", "40", "2026-11-05", "2026-11-05");
        asha.post(tea + "/reopen", correction(0, "Wrong date"));
        assertThat(asha.post(tea + "/mark-paid", markPaid(1, "2026-11-08")).status()).isEqualTo(200);
        unpaid(business, "500", TODAY.minusDays(1));
        unpaid(business, "600", TODAY);
        assertThat(asha.post(expensesOf(business) + "/" + unpaid(business, "77", TODAY.minusDays(1)) + "/void",
                correction(0, "Mistake")).status()).isEqualTo(200);
    }

    /** {@code dueIn} is in days from today. An invoice cannot be due before its own date, hence 31 March. */
    private String issued(UUID business, String customerId, String price, int dueIn) {
        var id = create(asha, invoicesOf(business), invoice(customerId, line("Paper", "1", price, null))
                .replace("2026-12-27", "2026-03-31").replace("2027-01-26", TODAY.plusDays(dueIn).toString()));
        assertThat(issue(asha, business, id, new BigDecimal(price).setScale(2).toString()).status()).isEqualTo(200);
        return id;
    }

    private String pay(UUID business, String customerId, String invoiceId, String amount, String date) {
        return create(asha, paymentsOf(business),
                payment(customerId, amount, invoiceId, amount).replace("2026-12-27", date));
    }

    private String spend(UUID business, String category, String description, String amount, String date, String paid) {
        return create(asha, expensesOf(business),
                expense(categoryId(asha, business, category), description, amount, paidOn(paid))
                        .replace("2026-12-01\", \"dueDate", date + "\", \"dueDate"));
    }

    private String unpaid(UUID business, String amount, LocalDate due) {
        return create(asha, expensesOf(business), expense(categoryId(asha, business, "Rent"), "Rent", amount, null)
                .replace("2026-12-01", "2026-11-20").replace("2026-12-15", due.toString()));
    }

    private Browser.Response report(String path) {
        return asha.get(ORGANIZATIONS + "/" + shop + "/reports" + path);
    }

    private Map<String, Object> summary(String period) {
        return report("/summary" + period).json("$");
    }

    private Map<String, String> errors(String path) {
        var response = report(path);
        assertThat(response.status()).isEqualTo(400);
        return response.json("$.errors");
    }

    private static String sum(List<String> amounts) {
        return amounts.stream().map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add).toString();
    }
}
