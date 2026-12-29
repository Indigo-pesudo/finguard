package com.finguard.insights.internal;

import static com.finguard.expenses.ExpenseApi.budget;
import static com.finguard.expenses.ExpenseApi.budgetsOf;
import static com.finguard.expenses.ExpenseApi.categoriesOf;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.paidOn;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Limits, spending and their alerts through the real API, on a day that the test chooses. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AlertIntegrationTest.ChosenTime.class})
class BudgetIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    AlertIntegrationTest.ChosenClock clock;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String travel;

    @BeforeEach
    void setUp() throws SQLException {
        clock.now = Instant.parse("2026-12-28T06:30:00Z");
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        travel = categoryId(asha, shop, "Travel");
    }

    // Comparing

    @Test
    void comparesTheLimitWithWhatWasSpentInTheMonth() {
        set("2026-12-01", "1000");
        assertMonth("2026-12-31", "1000.00", "0.00", "1000.00", "0", "WITHIN");
        // The first and the last day count, paid or not. The days around the month and void expenses do not.
        spend("100.10", "2026-12-01");
        create(asha, expensesOf(shop), dated("200.20", "2026-12-28").replace("\"payment\": null",
                "\"payment\": " + paidOn("2026-12-28")));
        spend("5000", "2026-11-30");
        var wrong = spend("7000", "2026-12-02");
        voidExpense(wrong);
        assertMonth("2026-12-01", "1000.00", "300.30", "699.70", "30", "WITHIN");

        clock.now = Instant.parse("2027-01-01T06:30:00Z");
        spend("499.69", "2026-12-31");
        spend("50", "2027-01-01");
        assertMonth("2026-12-01", "1000.00", "799.99", "200.01", "79", "WITHIN");
        spend("0.01", "2026-12-31");
        assertMonth("2026-12-01", "1000.00", "800.00", "200.00", "80", "NEAR");
        spend("200", "2026-12-31");
        assertMonth("2026-12-01", "1000.00", "1000.00", "0.00", "100", "NEAR");
        spend("0.01", "2026-12-31");
        assertMonth("2026-12-01", "1000.00", "1000.01", "-0.01", "100", "OVER");
        // Nothing is carried over.
        assertMonth("2027-01-01", "1000.00", "50.00", "950.00", "5", "WITHIN");
    }

    @Test
    void aNewLimitAppliesFromItsMonthOnAndReplacesLaterPlans() {
        clock.now = Instant.parse("2026-10-15T06:30:00Z");
        set("2026-10-20", "1000");
        clock.now = Instant.parse("2026-12-28T06:30:00Z");
        set("2027-02-01", "3000");
        set("2026-12-01", "2000");
        assertThat(limits("2026-09-01", "2026-10-01", "2026-11-01", "2026-12-01", "2027-01-01", "2027-02-01"))
                .containsExactly(null, "1000.00", "1000.00", "2000.00", "2000.00", "2000.00");
        set("2027-01-01", null);
        assertThat(limits("2026-12-01", "2027-01-01", "2027-06-01")).containsExactly("2000.00", null, null);
        set("2027-06-01", "500");
        assertThat(limits("2027-05-01", "2027-06-01")).containsExactly(null, "500.00");
        // The same as the months before, so no row is needed.
        set("2026-12-01", "1000.00");
        assertThat(limits("2026-11-01", "2026-12-01", "2027-06-01")).containsExactly("1000.00", "1000.00", "1000.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM budgets", Integer.class)).isEqualTo(1);

        var events = asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
        assertThat(events.<String>json("$.events[0].action")).isEqualTo("BUDGET_CHANGED");
        assertThat(events.<String>json("$.events[0].changes.category.after")).isEqualTo("Travel");
        assertThat(events.<String>json("$.events[0].changes.budget.before")).isEqualTo("2000.00");
        assertThat(events.<String>json("$.events[0].changes.budget.after")).isEqualTo("1000.00");
        assertThat(events.<String>json("$.events[0].changes.budgetFrom.after")).isEqualTo("2026-12-01");
    }

    @Test
    void aMonthIsOverAtMidnightInIndia() {
        clock.now = Instant.parse("2026-12-31T18:29:59Z");
        set("2026-12-01", "1000");
        assertThat(month("2026-12-01").<Boolean>json("$.over")).isFalse();
        clock.now = Instant.parse("2026-12-31T18:30:00Z");
        assertThat(month("2026-12-01").<Boolean>json("$.over")).isTrue();
        assertFieldError(put("2026-12-01", "2000"), "month");
        assertFieldError(put("2026-12-01", null), "month");
        assertThat(limits("2026-12-01")).containsExactly("1000.00");
    }

    @Test
    void refusesWrongLimitsAndMonths() {
        for (var amount : List.of("0", "0.00", "-1", "1.001", "lots", "1234567890123")) {
            assertFieldError(put("2026-12-01", amount), "amount");
        }
        assertFieldError(put("1926-12-01", "5"), "month");
        assertFieldError(asha.put(budgetsOf(shop) + "/" + travel, "{\"amount\": \"5\"}"), "month");
        assertThat(asha.get(budgetsOf(shop)).status()).isEqualTo(400);
        assertThat(month("December").status()).isEqualTo(400);
        assertThat(month("1926-12-01").status()).isEqualTo(400);
        assertThat(asha.put(budgetsOf(shop) + "/" + UUID.randomUUID(), budget("2026-12-01", "5")).status())
                .isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM budgets", Integer.class)).isZero();
    }

    @Test
    void anArchivedCategoryKeepsItsLimitUntilItIsRemoved() {
        set("2026-12-01", "1000");
        assertThat(asha.post(categoriesOf(shop) + "/" + travel + "/archive", "").status()).isEqualTo(200);
        assertThat(month("2026-12-01").<List<String>>json("$.categories[*].categoryName")).last().isEqualTo("Travel");
        var refused = put("2026-12-01", "2000");
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.<String>json("$.code")).isEqualTo("CATEGORY_ARCHIVED");
        set("2026-12-01", null);
        assertThat(month("2026-12-01").<List<String>>json("$.categories[*].categoryName")).doesNotContain("Travel");
    }

    @Test
    void changesAtTheSameTimeFollowEachOther() {
        var results = IntStream.rangeClosed(1, 6).mapToObj(i -> CompletableFuture.supplyAsync(
                () -> put("2026-12-01", i + "000"))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(results).allSatisfy(r -> assertThat(r.status()).as(r.body()).isEqualTo(200));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM budgets", Integer.class)).isEqualTo(1);
        // The history leads to the limit that is left.
        var events = asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
        assertThat(events.<String>json("$.events[0].changes.budget.after")).isEqualTo(limits("2026-12-01").getFirst());
    }

    @Test
    void nothingIsSavedWhenTheActivityLogFails() throws SQLException {
        set("2026-12-01", "1000");
        TestDatabase.execute(postgres,
                "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> 'BUDGET_CHANGED') NOT VALID");
        try {
            assertThat(put("2026-12-01", "2000").status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertThat(limits("2026-12-01")).containsExactly("1000.00");
    }

    // Alerts

    @Test
    void anAlertAppearsOnceNearTheLimitAndAnotherOverIt() {
        set("2026-12-01", "10000");
        spend("7999.99", "2026-12-05");
        assertThat(check()).containsExactly(0, 0);
        spend("0.01", "2026-12-06");
        assertThat(check()).containsExactly(1, 0);
        assertThat(messages("OPEN"))
                .containsExactly("Travel spending in December 2026 is ₹8,000, which is 80% of its ₹10,000 limit.");
        assertThat(check()).containsExactly(0, 0);
        var last = spend("4000.50", "2026-12-28");
        assertThat(check()).containsExactly(1, 1);
        assertThat(messages("OPEN")).containsExactly(
                "Travel spending in December 2026 is ₹12,000.50, which is ₹2,000.50 over its ₹10,000 limit.");
        voidExpense(last);
        assertThat(check()).containsExactly(1, 1);
        assertThat(messages("OPEN")).singleElement().asString().contains("80%");
    }

    @Test
    void aDismissedAlertReturnsOnlyWhenTheLimitChanges() {
        set("2026-12-01", "1000");
        spend("1500", "2026-12-05");
        check();
        var id = alerts("OPEN").<String>json("$.alerts[0].id");
        assertThat(asha.post(ORGANIZATIONS + "/" + shop + "/alerts/" + id + "/dismiss", "").status()).isEqualTo(200);
        spend("100", "2026-12-06");
        assertThat(check()).containsExactly(0, 0);
        set("2026-12-01", "1200");
        assertThat(check()).containsExactly(1, 0);
        set("2026-12-01", null);
        assertThat(check()).containsExactly(0, 1);
    }

    @Test
    void onlyThisMonthAndTheLastRaiseAlertsAndAgeAloneResolvesNone() {
        clock.now = Instant.parse("2026-10-15T06:30:00Z");
        set("2026-10-01", "1000");
        clock.now = Instant.parse("2026-12-28T06:30:00Z");
        spend("2000", "2026-10-31");
        assertThat(check()).containsExactly(0, 0);
        var november = spend("2000", "2026-11-01");
        assertThat(check()).containsExactly(1, 0);
        assertThat(messages("OPEN")).singleElement().asString().contains("November 2026");
        clock.now = Instant.parse("2027-06-01T06:30:00Z");
        assertThat(check()).containsExactly(0, 0);
        assertThat(messages("OPEN")).hasSize(1);
        voidExpense(november);
        assertThat(check()).containsExactly(0, 1);
    }

    // Database rules

    @Test
    void theDatabaseRefusesWrongRows() {
        var insert = "INSERT INTO budgets VALUES (?, ?, CAST(? AS date), CAST(? AS numeric))";
        var other = createBusiness(asha, "Other");
        assertRefused("fk_budgets_category", insert, other, UUID.fromString(travel), "2026-12-01", "5");
        assertRefused("ck_budgets_first_month", insert, shop, UUID.fromString(travel), "2026-12-02", "5");
        assertRefused("ck_budgets_amount", insert, shop, UUID.fromString(travel), "2026-12-01", "0");
    }

    private void assertRefused(String message, String sql, Object... arguments) {
        assertThatThrownBy(() -> jdbc.update(sql, arguments)).hasStackTraceContaining(message);
    }

    private Browser.Response put(String month, String amount) {
        return asha.put(budgetsOf(shop) + "/" + travel, budget(month, amount));
    }

    private void set(String month, String amount) {
        var response = put(month, amount);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    private Browser.Response month(String month) {
        return asha.get(budgetsOf(shop) + "?month=" + month);
    }

    /** The limits of Travel. */
    private List<String> limits(String... months) {
        return List.of(months).stream()
                .map(m -> (String) travelIn(m).get("limit")).collect(Collectors.toList());
    }

    private Map<String, Object> travelIn(String month) {
        return month(month).<List<Map<String, Object>>>json("$.categories[?(@.categoryName == 'Travel')]").getFirst();
    }

    private void assertMonth(String month, String limit, String spent, String left, String percentage, String level) {
        assertThat(travelIn(month)).containsEntry("limit", limit).containsEntry("spent", spent)
                .containsEntry("left", left).containsEntry("percentage", percentage).containsEntry("level", level);
    }

    private String dated(String amount, String date) {
        return expense(travel, "Taxi", amount, null).replace("2026-12-01", date).replace("2026-12-15", date);
    }

    private String spend(String amount, String date) {
        return create(asha, expensesOf(shop), dated(amount, date));
    }

    private void voidExpense(String id) {
        assertThat(asha.post(expensesOf(shop) + "/" + id + "/void", correction(0, "Mistake")).status()).isEqualTo(200);
    }

    private Browser.Response alerts(String status) {
        return asha.get(ORGANIZATIONS + "/" + shop + "/alerts?status=" + status);
    }

    private List<String> messages(String status) {
        return alerts(status).json("$.alerts[*].message");
    }

    /** How many alerts were raised and resolved. */
    private List<Integer> check() {
        var response = asha.post(ORGANIZATIONS + "/" + shop + "/alerts/check", "");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return List.of(response.json("$.raised"), response.json("$.resolved"));
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }
}
