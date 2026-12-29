package com.finguard.expenses;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.expenses.ExpenseApi.categoriesOf;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.link;
import static com.finguard.expenses.ExpenseApi.paidOn;
import static com.finguard.expenses.ExpenseApi.recurring;
import static com.finguard.expenses.ExpenseApi.recurringOf;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RecurringExpenseIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String expenses;
    private String schedules;
    private String rent;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        expenses = expensesOf(shop);
        schedules = recurringOf(shop);
        rent = categoryId(asha, shop, "Rent");
    }

    // Schedules

    @Test
    void createsAndChangesASchedule() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var id = create(asha, schedules, recurring(rent, " Shop rent ", "25000.5", "MONTHLY", today.toString()));
        var saved = asha.get(schedules + "/" + id);
        assertThat(saved.<String>json("$.description")).isEqualTo("Shop rent");
        assertThat(saved.<String>json("$.amount")).isEqualTo("25000.50");
        assertThat(saved.<String>json("$.nextDueOn")).isEqualTo(today.toString());
        assertThat(actions()).startsWith("RECURRING_EXPENSE_CREATED");

        var changed = recurring(rent, "Shop rent", "26000", "QUARTERLY", today.toString());
        assertThat(asha.put(schedules + "/" + id + "?version=0", changed).<String>json("$.amount"))
                .isEqualTo("26000.00");
        assertThat(this.<String>event("expenseAmount.before")).isEqualTo("25000.50");
        assertThat(this.<String>event("frequency.after")).isEqualTo("QUARTERLY");
        assertThat(this.<String>event("recurringExpense.after")).isEqualTo("Shop rent");
        // Someone who still sees the old version overwrites nothing.
        assertCode(asha.put(schedules + "/" + id + "?version=0", changed), "CHANGED_BY_SOMEONE_ELSE");
        // Saving without a change adds nothing to the activity log.
        assertThat(asha.put(schedules + "/" + id + "?version=1", changed).<Integer>json("$.version")).isEqualTo(1);
        assertThat(actions()).filteredOn("RECURRING_EXPENSE_UPDATED"::equals).hasSize(1);
        assertThat(asha.get(schedules).<List<String>>json("$[*].description")).containsExactly("Shop rent");
    }

    @ParameterizedTest
    @CsvSource({"'\"amount\": \"100\"', '\"amount\": \"0\"', amount",
            "'\"amount\": \"100\"', '\"amount\": \"1.001\"', amount",
            "'\"amount\": \"100\"', '\"amount\": \"-1\"', amount",
            "'\"Rent\"', '\" \"', description",
            "'\"MONTHLY\"', 'null', frequency",
            "2026-12-05, 0206-12-05, firstDueOn",
            "'\"endsOn\": null', '\"endsOn\": \"0206-12-05\"', endsOn"})
    void refusesWrongDetails(String from, String to, String field) {
        assertFieldError(asha.post(schedules, monthly("Rent", "100").replace(from, to)), field);
        assertThat(asha.get(schedules).<List<Object>>json("$")).isEmpty();
    }

    @Test
    void refusesACategoryOrVendorThatIsArchivedOrOfAnotherBusiness() {
        var other = createBusiness(asha, "Other");
        assertFieldError(asha.post(schedules, monthly("Rent", "100").replace(rent, categoryId(asha, other, "Rent"))),
                "categoryId");
        var foreign = createContact(asha, other, contact("Foreign", false, true, "27", null));
        assertFieldError(asha.post(schedules, withVendor(monthly("Rent", "100"), foreign)), "vendorId");

        var id = create(asha, schedules, monthly("Rent", "100"));
        asha.post(categoriesOf(shop) + "/" + rent + "/archive", "");
        assertFieldError(asha.post(schedules, monthly("Rent", "100")), "categoryId");
        // What it already has may stay.
        assertThat(asha.put(schedules + "/" + id + "?version=0", monthly("Rent", "200")).status()).isEqualTo(200);
    }

    // Links

    @Test
    void aNewExpenseCanBeTheBillOfTheMonthItIsDueIn() {
        var id = create(asha, schedules, monthly("Shop rent", "100"));
        var bill = create(asha, expenses, billFor(id, null));
        var saved = asha.get(expenses + "/" + bill);
        assertThat(saved.<Map<String, String>>json("$.recurring")).containsExactlyInAnyOrderEntriesOf(
                Map.of("recurringExpenseId", id, "description", "Shop rent", "period", "2026-12-01"));
        assertThat(this.<String>event("recurringExpense.after")).isEqualTo("Shop rent");
        assertThat(this.<String>event("recurringPeriod.after")).isEqualTo("2026-12-01");
        // Any day of a month means that month.
        var january = create(asha, expenses, billFor(id, "2027-01-20"));
        assertThat(asha.get(expenses + "/" + january).<String>json("$.recurring.period")).isEqualTo("2027-01-01");
    }

    @Test
    void aBillForThisMonthMovesTheNextDueDateWhetherPaidOrNotAndVoidingMovesItBack() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var id = create(asha, schedules, recurring(rent, "Rent", "100", "MONTHLY", today.toString()));
        var body = billFor(id, null).replace("2026-12-15", today.toString());
        assertThat(nextDueOn(id)).isEqualTo(today.toString());

        var bill = create(asha, expenses, body);
        assertThat(nextDueOn(id)).isEqualTo(today.plusMonths(1).toString());
        assertThat(asha.post(expenses + "/" + bill + "/void", correction(0, "Mistake")).status()).isEqualTo(200);
        assertThat(nextDueOn(id)).isEqualTo(today.toString());

        // The month is free again after voiding.
        create(asha, expenses, body.replace("\"payment\": null", "\"payment\": " + paidOn("2026-12-02")));
        assertThat(nextDueOn(id)).isEqualTo(today.plusMonths(1).toString());
    }

    @Test
    void oneMonthHasOneBill() {
        var id = create(asha, schedules, monthly("Rent", "100"));
        create(asha, expenses, billFor(id, null));
        assertFieldError(asha.post(expenses, billFor(id, null)), "recurring.period");
        var second = create(asha, expenses, expense(rent, "Rent again", "100", null));
        assertFieldError(asha.put(expenses + "/" + second + "/recurring?version=0", link(id, null)),
                "recurring.period");
        assertThat(asha.get(expenses + "/" + second).<Object>json("$.recurring")).isNull();
        // Another schedule has its own months.
        var other = create(asha, schedules, monthly("Parking", "10"));
        assertThat(asha.put(expenses + "/" + second + "/recurring?version=0", link(other, null)).status())
                .isEqualTo(200);
    }

    @Test
    void manyBillsForOneMonthAtOnceLinkOnlyOne() {
        var id = create(asha, schedules, monthly("Rent", "100"));
        var bills = IntStream.range(0, 6).mapToObj(i -> create(asha, expenses, expense(rent, "Rent", "100", null)))
                .toList();
        var statuses = bills.stream().map(bill -> CompletableFuture.supplyAsync(
                () -> asha.put(expenses + "/" + bill + "/recurring?version=0", link(id, null)).status())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(statuses).containsExactly(200, 400, 400, 400, 400, 400);
    }

    @Test
    void sendingANewBillAgainWithTheSameKeyReturnsTheFirst() {
        var id = create(asha, schedules, monthly("Rent", "100"));
        var key = UUID.randomUUID().toString();
        var first = asha.postWithKey(expenses, billFor(id, null), key);
        assertThat(asha.postWithKey(expenses, billFor(id, null), key).<String>json("$.id"))
                .isEqualTo(first.<String>json("$.id"));
        assertCode(asha.postWithKey(expenses, billFor(id, "2027-01-01"), key), "IDEMPOTENCY_KEY_USED");
        assertCode(asha.postWithKey(expenses, expense(rent, "Bill", "100", null), key), "IDEMPOTENCY_KEY_USED");
    }

    @Test
    void aBillMustBeForAMonthInWhichItIsDue() {
        var id = create(asha, schedules, recurring(rent, "Insurance", "100", "QUARTERLY", "2026-12-05"));
        assertFieldError(asha.post(expenses, billFor(id, "2027-01-01")), "recurring.period");
        create(asha, expenses, billFor(id, "2027-03-01"));
        assertFieldError(asha.post(expenses, billFor(UUID.randomUUID().toString(), null)),
                "recurring.recurringExpenseId");
        assertFieldError(asha.post(expenses, billFor(id, "0206-12-01")), "recurring.period");
    }

    @Test
    void aPaidExpenseCanBeLinkedAndNothingElseChanges() {
        var id = create(asha, schedules, monthly("Shop rent", "100"));
        var paid = create(asha, expenses, expense(rent, "December", "90", paidOn("2026-12-02")));
        var before = asha.get(expenses + "/" + paid).<Map<String, Object>>json("$");

        var linked = asha.put(expenses + "/" + paid + "/recurring?version=0", link(id, null));
        assertThat(linked.status()).as(linked.body()).isEqualTo(200);
        Map<String, Object> after = linked.json("$");
        assertThat(after).usingRecursiveComparison().ignoringFields("recurring", "version").isEqualTo(before);
        assertThat(actions()).startsWith("EXPENSE_LINK_CHANGED");
        assertThat(this.<String>event("recurringExpense.after")).isEqualTo("Shop rent");
        assertThat(this.<String>event("description.after")).isEqualTo("December");

        assertCode(asha.put(expenses + "/" + paid + "/recurring?version=0", link(id, null)),
                "CHANGED_BY_SOMEONE_ELSE");
        var removed = asha.put(expenses + "/" + paid + "/recurring?version=1", "{\"recurring\": null}");
        assertThat(removed.<Object>json("$.recurring")).isNull();
        assertThat(this.<String>event("recurringExpense.before")).isEqualTo("Shop rent");
    }

    @Test
    void aVoidExpenseKeepsItsLinkAndEditingAnExpenseCannotChangeIt() {
        var id = create(asha, schedules, monthly("Rent", "100"));
        var bill = create(asha, expenses, billFor(id, null));
        assertFieldError(asha.put(expenses + "/" + bill + "?version=0", billFor(id, "2027-01-01")), "recurring");
        assertThat(asha.put(expenses + "/" + bill + "?version=0", expense(rent, "Bill", "120", null))
                .<String>json("$.recurring.period")).isEqualTo("2026-12-01");
        asha.post(expenses + "/" + bill + "/void", correction(1, "Mistake"));
        assertCode(asha.put(expenses + "/" + bill + "/recurring?version=2", "{\"recurring\": null}"),
                "EXPENSE_STATUS_CHANGED");
        assertThat(asha.get(expenses + "/" + bill).<String>json("$.recurring.period")).isEqualTo("2026-12-01");
    }

    @Test
    void movingTheDueDayKeepsTheBills() {
        var id = create(asha, schedules, monthly("Rent", "100"));
        var bill = create(asha, expenses, billFor(id, null));
        assertThat(asha.put(schedules + "/" + id + "?version=0",
                monthly("Rent", "100").replace("2026-12-05", "2026-12-20")).status()).isEqualTo(200);
        assertThat(asha.get(expenses + "/" + bill).<String>json("$.recurring.period")).isEqualTo("2026-12-01");
        assertFieldError(asha.post(expenses, billFor(id, null)), "recurring.period");
    }

    @Test
    void suggestsPastExpensesOfTheSameCategoryAndVendor() {
        var landlord = createContact(asha, shop, contact("Landlord", false, true, "27", null));
        var id = create(asha, schedules, withVendor(monthly("Rent", "100"), landlord));
        var linked = create(asha, expenses, billFor(id, null));
        create(asha, expenses, withVendor(expense(rent, "Match", "1", paidOn("2026-12-02")), landlord));
        create(asha, expenses, expense(rent, "No vendor", "1", null));
        create(asha, expenses, withVendor(expense(categoryId(asha, shop, "Travel"), "Travel", "1", null), landlord));
        create(asha, expenses, withVendor(expense(rent, "Old", "1", null), landlord)
                .replace("2026-12-01", LocalDate.now(ZoneId.of("Asia/Kolkata")).minusMonths(12).minusDays(1).toString()));
        var wrong = create(asha, expenses, withVendor(expense(rent, "Void", "1", null), landlord));
        asha.post(expenses + "/" + wrong + "/void", correction(0, "Mistake"));

        var bills = asha.get(schedules + "/" + id + "/expenses");
        assertThat(bills.<List<String>>json("$.linked[*].id")).containsExactly(linked);
        assertThat(bills.<List<String>>json("$.suggested[*].description")).containsExactly("Match");
    }

    // Database rules

    @Test
    void theDatabaseLetsOnlyTheLinkOfAPaidExpenseChange() {
        var id = UUID.fromString(create(asha, schedules, monthly("Rent", "100")));
        var paid = UUID.fromString(create(asha, expenses, expense(rent, "Paid", "40", paidOn("2026-12-02"))));
        jdbc.update("UPDATE expenses SET recurring_expense_id = ?, recurring_period = '2026-11-01' WHERE id = ?", id,
                paid);
        for (var change : List.of("amount = 41", "expense_date = '2026-11-30'", "due_date = '2026-12-16'",
                "description = 'Other'", "vendor_id = uuidv7()", "category_id = uuidv7()", "created_at = now()",
                "request_hash = repeat('0', 64)", "idempotency_key = uuidv7()", "created_by = uuidv7()",
                "voided_at = now(), voided_by = created_by, void_reason = 'x'",
                "recurring_period = '2026-10-01', amount = 41")) {
            assertRefused("Paid and void", "UPDATE expenses SET " + change + " WHERE id = ?", paid);
        }
    }

    @Test
    void theDatabaseProtectsLinks() {
        var id = UUID.fromString(create(asha, schedules, monthly("Rent", "100")));
        var first = UUID.fromString(create(asha, expenses, billFor(id.toString(), null)));
        var second = UUID.fromString(create(asha, expenses, expense(rent, "Second", "40", null)));
        var set = "UPDATE expenses SET recurring_expense_id = ?, recurring_period = ?::date WHERE id = ?";
        assertRefused("uq_expenses_recurring_period", set, id, "2026-12-01", second);
        assertRefused("ck_expenses_recurring_period", set, id, "2026-11-02", second);
        assertRefused("ck_expenses_recurring_complete", set, id, null, second);
        var other = createBusiness(asha, "Other");
        var foreign = UUID.fromString(create(asha, recurringOf(other),
                monthly("Rent", "100").replace(rent, categoryId(asha, other, "Rent"))));
        assertRefused("fk_expenses_recurring_expense", set, foreign, "2026-11-01", second);

        asha.post(expenses + "/" + first + "/void", correction(0, "Mistake"));
        assertRefused("Paid and void", set, null, null, first);
        assertRefused("permission denied", "DELETE FROM recurring_expenses");
    }

    private String monthly(String description, String amount) {
        return recurring(rent, description, amount, "MONTHLY", "2026-12-05");
    }

    /** An unpaid expense due on 15 December 2026. */
    private String billFor(String recurringExpenseId, String period) {
        var body = expense(rent, "Bill", "100", null);
        return body.substring(0, body.lastIndexOf('}')) + ", " + link(recurringExpenseId, period).substring(1);
    }

    private static String withVendor(String body, String vendorId) {
        return body.replace("\"vendorId\": null", "\"vendorId\": \"" + vendorId + "\"");
    }

    private String nextDueOn(String id) {
        return asha.get(schedules + "/" + id).json("$.nextDueOn");
    }

    private List<String> actions() {
        return asha.get(ORGANIZATIONS + "/" + shop + "/audit-events").json("$.events[*].action");
    }

    /** Part of the latest event, such as "amount.after". */
    private <T> T event(String path) {
        return asha.get(ORGANIZATIONS + "/" + shop + "/audit-events").json("$.events[0].changes." + path);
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
        assertThatThrownBy(() -> jdbc.update(sql, arguments)).as(sql).hasMessageContaining(message);
    }
}
