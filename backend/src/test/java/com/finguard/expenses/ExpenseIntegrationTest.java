package com.finguard.expenses;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.expenses.ExpenseApi.categoriesOf;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.markPaid;
import static com.finguard.expenses.ExpenseApi.paidOn;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.details;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ExpenseIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String expenses;
    private String rent;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        expenses = expensesOf(shop);
        rent = categoryId(asha, shop, "Rent");
    }

    // Recording

    @Test
    void recordsAnUnpaidExpense() {
        var vendor = createContact(asha, shop, contact("Landlord", false, true, "27", null));
        var response = asha.post(expenses, expense(rent, " December rent ", "12000.5", null)
                .replace("\"vendorId\": null", "\"vendorId\": \"" + vendor + "\""));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        assertThat(response.<Map<String, Object>>json("$")).containsEntry("description", "December rent")
                .containsEntry("amount", "12000.50").containsEntry("categoryName", "Rent")
                .containsEntry("vendorName", "Landlord").containsEntry("status", "UNPAID")
                .containsEntry("version", 0).containsEntry("payments", List.of());
        assertThat(asha.get(expenses + "/" + response.json("$.id")).body()).isEqualTo(response.body());
        assertThat(actions()).startsWith("EXPENSE_RECORDED");
        assertThat(change("expenseAmount")).isEqualTo("12000.50");
        assertThat(change("vendorName")).isEqualTo("Landlord");
    }

    @Test
    void recordsAPaidExpenseAndItsPaymentTogether() {
        var response = asha.post(expenses, expense(rent, "Tea", "40", paidOn("2026-12-02")));
        assertThat(response.<String>json("$.status")).isEqualTo("PAID");
        assertThat(response.<Map<String, Object>>json("$.payments[0]")).containsEntry("amount", "40.00")
                .containsEntry("paidOn", "2026-12-02").containsEntry("method", "UPI")
                .containsEntry("reversal", null);
        assertThat(actions()).filteredOn(a -> a.startsWith("EXPENSE")).containsExactly("EXPENSE_RECORDED");
        assertThat(change("paidOn")).isEqualTo("2026-12-02");
    }

    @Test
    void theDueDateIsTheExpenseDateUnlessGiven() {
        var response = asha.post(expenses, expense(rent, "Tea", "40", null).replace("\"2026-12-15\"", "null"));
        assertThat(response.<String>json("$.dueDate")).isEqualTo("2026-12-01");
    }

    @ParameterizedTest
    @CsvSource({"40,0", "40,-1", "40,1.234", "40,1e3", "40,''", "40,1234567890123"})
    void refusesAWrongAmount(String from, String to) {
        assertFieldError(asha.post(expenses, expense(rent, "Tea", from, null).replace("\"40\"", "\"" + to + "\"")),
                "amount");
    }

    @Test
    void checksDates() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var body = expense(rent, "Tea", "40", null);
        assertFieldError(asha.post(expenses, body.replace("2026-12-01", today.plusDays(1).toString())
                .replace("2026-12-15", today.plusDays(9).toString())), "expenseDate");
        assertFieldError(asha.post(expenses, body.replace("2026-12-15", "2026-11-30")), "dueDate");
        assertFieldError(asha.post(expenses, body.replace("2026-12-01", "0206-12-01")), "expenseDate");
        assertThat(asha.post(expenses, body.replace("2026-12-15", today.plusDays(30).toString())).status())
                .isEqualTo(201);
        assertFieldError(asha.post(expenses, expense(rent, "Tea", "40", paidOn(today.plusDays(1).toString()))),
                "payment.paidOn");
        // Paying in advance is normal.
        assertThat(asha.post(expenses, expense(rent, "Tea", "40", paidOn("2026-11-01"))).status()).isEqualTo(201);
        assertFieldError(asha.post(expenses, expense(rent, "Tea", "40", paidOn("2026-12-02").replace("\"UPI\"", "null"))),
                "payment.method");
        assertThat(count("expense_payments")).isEqualTo(1);
    }

    @Test
    void refusesACategoryOrVendorThatIsWrongArchivedOrOfAnotherBusiness() {
        var other = createBusiness(asha, "Other");
        for (var wrong : List.of(categoryId(asha, other, "Rent"), UUID.randomUUID().toString())) {
            assertFieldError(asha.post(expenses, expense(wrong, "Tea", "40", null)), "categoryId");
        }
        asha.post(categoriesOf(shop) + "/" + rent + "/archive", "");
        assertFieldError(asha.post(expenses, expense(rent, "Tea", "40", null)), "categoryId");
        asha.post(categoriesOf(shop) + "/" + rent + "/restore", "");

        var foreign = createContact(asha, other, contact("Foreign", false, true, "27", null));
        var onlyCustomer = createContact(asha, shop, customer("Ravi"));
        var archived = createContact(asha, shop, contact("Old vendor", false, true, "27", null));
        asha.post(contactsOf(shop) + "/" + archived + "/archive", "");
        for (var wrong : List.of(foreign, onlyCustomer, archived, UUID.randomUUID().toString())) {
            assertFieldError(asha.post(expenses, withVendor(wrong)), "vendorId");
        }
        assertThat(count("expenses")).isZero();
    }

    // Sending a form twice

    @Test
    void theSameKeyRecordsOneExpense() {
        var key = UUID.randomUUID().toString();
        var body = expense(rent, "Tea", "40", paidOn("2026-12-02"));
        var first = asha.postWithKey(expenses, body, key);
        assertThat(first.status()).isEqualTo(201);
        assertThat(asha.postWithKey(expenses, body.replace("\"40\"", "\"40.00\""), key).body()).isEqualTo(first.body());
        for (var different : List.of(body.replace("Tea", "Milk"), body.replace("\"40\"", "\"41\""),
                body.replace("2026-12-02", "2026-12-03"), body.replace("R-1", "R-2"),
                expense(rent, "Tea", "40", null))) {
            var refused = asha.postWithKey(expenses, different, key);
            assertThat(refused.status()).isEqualTo(409);
            assertThat(refused.<String>json("$.code")).isEqualTo("IDEMPOTENCY_KEY_USED");
        }
        assertThat(count("expenses")).isEqualTo(1);
        assertThat(count("expense_payments")).isEqualTo(1);

        var other = createBusiness(asha, "Other");
        assertThat(asha.postWithKey(expensesOf(other), expense(categoryId(asha, other, "Rent"), "Tea", "40", null), key)
                .status()).isEqualTo(201);
    }

    @Test
    void sendingTheSameFormManyTimesAtOnceRecordsOneExpense() throws Exception {
        var key = UUID.randomUUID().toString();
        var body = expense(rent, "Tea", "40", paidOn("2026-12-02"));
        var results = atOnce(8, i -> asha.postWithKey(expenses, body, key));
        assertThat(results).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertThat(results.stream().map(Browser.Response::body).distinct()).hasSize(1);
        assertThat(count("expenses")).isEqualTo(1);
    }

    @Test
    void oneKeyForDifferentCategoriesAtOnceRecordsOneExpense() throws Exception {
        var key = UUID.randomUUID().toString();
        List<String> ids = asha.get(categoriesOf(shop)).json("$[*].id");
        var results = atOnce(6, i -> asha.postWithKey(expenses, expense(ids.get(i), "Tea", "40", null), key));
        assertThat(statuses(results)).containsExactly(201, 409, 409, 409, 409, 409);
        assertThat(count("expenses")).isEqualTo(1);
    }

    // Changing

    @Test
    void changesAnUnpaidExpenseAndKeepsTheOldValues() {
        var id = unpaid("100");
        var changed = asha.put(expenses + "/" + id + "?version=0", expense(rent, "Tea", "90", null));
        assertThat(changed.<String>json("$.amount")).isEqualTo("90.00");
        assertThat(changed.<Integer>json("$.version")).isEqualTo(1);
        assertThat(actions()).startsWith("EXPENSE_UPDATED");
        assertThat(events().<Map<String, Object>>json("$.events[0].changes")).containsOnlyKeys("description",
                "expenseAmount");
        assertThat(events().<String>json("$.events[0].changes.expenseAmount.before")).isEqualTo("100.00");

        // An old version is refused, and saving without changes does nothing.
        assertCode(asha.put(expenses + "/" + id + "?version=0", expense(rent, "Tea", "80", null)),
                "CHANGED_BY_SOMEONE_ELSE");
        assertThat(asha.put(expenses + "/" + id + "?version=1", expense(rent, "Tea", "90", null))
                .<Integer>json("$.version")).isEqualTo(1);
        assertThat(actions()).filteredOn("EXPENSE_UPDATED"::equals).hasSize(1);
        assertFieldError(asha.put(expenses + "/" + id + "?version=1",
                expense(rent, "Tea", "90", paidOn("2026-12-02"))), "payment");
    }

    @Test
    void anArchivedCategoryAndVendorMayStayButNotBeChosen() {
        var vendor = createContact(asha, shop, contact("Landlord", false, true, "27", null));
        var id = create(asha, expenses, withVendor(vendor));
        var plain = unpaid("100");
        asha.post(categoriesOf(shop) + "/" + rent + "/archive", "");
        asha.post(contactsOf(shop) + "/" + vendor + "/archive", "");

        assertThat(asha.put(expenses + "/" + id + "?version=0", withVendor(vendor).replace("Tea", "Milk")).status())
                .isEqualTo(200);
        assertFieldError(asha.put(expenses + "/" + plain + "?version=0", withVendor(vendor)), "vendorId");
        var travel = create(asha, expenses, expense(categoryId(asha, shop, "Travel"), "Bus", "10", null));
        assertFieldError(asha.put(expenses + "/" + travel + "?version=0", expense(rent, "Bus", "10", null)),
                "categoryId");
    }

    // Paying, reopening and voiding

    /** The example from section 7 of the architecture. */
    @Test
    void aWrongPaymentDateIsCorrectedByReopeningAndPayingAgain() {
        var id = unpaid("12000");
        var path = expenses + "/" + id;
        var paid = asha.post(path + "/mark-paid", markPaid(0, "2026-12-05"));
        assertThat(paid.<String>json("$.status")).isEqualTo("PAID");
        assertThat(change("paidOn")).isEqualTo("2026-12-05");

        assertFieldError(asha.post(path + "/reopen", correction(1, " ")), "reason");
        var reopened = asha.post(path + "/reopen", correction(1, "Wrong payment date"));
        assertThat(reopened.<String>json("$.status")).isEqualTo("UNPAID");
        assertThat(actions()).startsWith("EXPENSE_REOPENED", "EXPENSE_PAID", "EXPENSE_RECORDED");
        assertThat(change("paidOn")).isEqualTo("2026-12-05");
        assertThat(change("expenseAmount")).isEqualTo("12000.00");
        assertThat(change("reversalReason")).isEqualTo("Wrong payment date");

        var again = asha.post(path + "/mark-paid", markPaid(2, "2026-12-08"));
        assertThat(again.<String>json("$.status")).isEqualTo("PAID");
        assertThat(again.<List<String>>json("$.payments[*].paidOn")).containsExactly("2026-12-08", "2026-12-05");
        assertThat(again.<Object>json("$.payments[0].reversal")).isNull();
        assertThat(again.<String>json("$.payments[1].reversal.reason")).isEqualTo("Wrong payment date");
        assertThat(jdbc.queryForObject("SELECT sum(amount)::text FROM expense_payments WHERE reversed_at IS NULL",
                String.class)).isEqualTo("12000.00");
    }

    @Test
    void anAmountCorrectedAfterReopeningIsPaidInFull() {
        var id = create(asha, expenses, expense(rent, "Tea", "40", paidOn("2026-12-02")));
        asha.post(expenses + "/" + id + "/reopen", correction(0, "Wrong amount"));
        asha.put(expenses + "/" + id + "?version=1", expense(rent, "Tea", "45", null));
        var paid = asha.post(expenses + "/" + id + "/mark-paid", markPaid(2, "2026-12-02"));
        assertThat(paid.<List<String>>json("$.payments[*].amount")).containsExactly("45.00", "40.00");
    }

    @Test
    void eachStatusAllowsOnlyItsOwnActions() {
        var paid = expenses + "/" + create(asha, expenses, expense(rent, "Tea", "40", paidOn("2026-12-02")));
        assertCode(asha.put(paid + "?version=0", expense(rent, "Tea", "41", null)), "EXPENSE_STATUS_CHANGED");
        assertCode(asha.post(paid + "/mark-paid", markPaid(0, "2026-12-02")), "EXPENSE_STATUS_CHANGED");
        assertCode(asha.post(paid + "/void", correction(0, "Mistake")), "EXPENSE_STATUS_CHANGED");

        var unpaid = expenses + "/" + unpaid("50");
        assertCode(asha.post(unpaid + "/reopen", correction(0, "Mistake")), "EXPENSE_STATUS_CHANGED");
        assertCode(asha.post(unpaid + "/mark-paid", markPaid(7, "2026-12-02")), "CHANGED_BY_SOMEONE_ELSE");
        assertFieldError(asha.post(unpaid + "/void", correction(0, "")), "reason");
        var voided = asha.post(unpaid + "/void", correction(0, " Entered twice "));
        assertThat(voided.<String>json("$.status")).isEqualTo("VOID");
        assertThat(voided.<Boolean>json("$.overdue")).isFalse();
        assertThat(voided.<String>json("$.voided.reason")).isEqualTo("Entered twice");
        assertThat(change("voidReason")).isEqualTo("Entered twice");

        assertCode(asha.put(unpaid + "?version=1", expense(rent, "Tea", "41", null)), "EXPENSE_STATUS_CHANGED");
        for (var action : List.of("/reopen", "/void")) {
            assertCode(asha.post(unpaid + action, correction(1, "Mistake")), "EXPENSE_STATUS_CHANGED");
        }
        assertCode(asha.post(unpaid + "/mark-paid", markPaid(1, "2026-12-02")), "EXPENSE_STATUS_CHANGED");
    }

    // At the same time

    @Test
    void onlyOneOfManySimultaneousPaymentsOrReopeningsWins() throws Exception {
        var path = expenses + "/" + unpaid("100");
        assertThat(statuses(atOnce(6, i -> asha.post(path + "/mark-paid", markPaid(0, "2026-12-02")))))
                .containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(count("expense_payments")).isEqualTo(1);
        assertThat(statuses(atOnce(6, i -> asha.post(path + "/reopen", correction(1, "Bounced")))))
                .containsExactly(200, 409, 409, 409, 409, 409);
        assertThat(actions()).filteredOn("EXPENSE_REOPENED"::equals).hasSize(1);
    }

    @Test
    void payingChangingAndVoidingAtTheSameTimeNeverBothSucceed() throws Exception {
        for (int round = 0; round < 6; round++) {
            var path = expenses + "/" + unpaid("100");
            var results = atOnce(3, i -> switch (i) {
                case 0 -> asha.post(path + "/mark-paid", markPaid(0, "2026-12-02"));
                case 1 -> asha.put(path + "?version=0", expense(rent, "Tea", "999", null));
                default -> asha.post(path + "/void", correction(0, "Mistake"));
            });
            assertThat(statuses(results)).containsExactly(200, 409, 409);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXPENSE_RECORDED", "EXPENSE_PAID", "EXPENSE_REOPENED", "EXPENSE_VOIDED"})
    void nothingIsSavedWhenTheActivityLogFails(String action) throws SQLException {
        var unpaid = expenses + "/" + unpaid("100");
        var paid = expenses + "/" + create(asha, expenses, expense(rent, "Milk", "40", paidOn("2026-12-02")));
        var before = asha.get(expenses).body();
        TestDatabase.execute(postgres, "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> '"
                + action + "') NOT VALID");
        try {
            var response = switch (action) {
                case "EXPENSE_RECORDED" -> asha.post(expenses, expense(rent, "New", "1", paidOn("2026-12-02")));
                case "EXPENSE_PAID" -> asha.post(unpaid + "/mark-paid", markPaid(0, "2026-12-02"));
                case "EXPENSE_REOPENED" -> asha.post(paid + "/reopen", correction(0, "Bounced"));
                default -> asha.post(unpaid + "/void", correction(0, "Mistake"));
            };
            assertThat(response.status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertThat(asha.get(expenses).body()).isEqualTo(before);
    }

    // Lists

    @Test
    void filtersFollowTheStatus() {
        var today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        due("1", today.minusDays(1));
        due("2", today);
        due("3", today.plusDays(5));
        create(asha, expenses, expense(rent, "Paid", "4", paidOn("2026-12-02")));
        var reopened = create(asha, expenses, expense(rent, "Reopened", "5", paidOn("2026-12-02"))
                .replace("2026-12-15", today.toString()));
        asha.post(expenses + "/" + reopened + "/reopen", correction(0, "Bounced"));
        asha.post(expenses + "/" + due("6", today.minusDays(1)) + "/void", correction(0, "Mistake"));

        assertThat(amounts("")).hasSize(6);
        assertThat(amounts("?status=UNPAID")).containsExactlyInAnyOrder("1.00", "2.00", "3.00", "5.00");
        // Due today is not late yet.
        assertThat(amounts("?status=OVERDUE")).containsExactly("1.00");
        assertThat(amounts("?status=PAID")).containsExactly("4.00");
        assertThat(amounts("?status=VOID")).containsExactly("6.00");
        // The status shown on each expense agrees with the filter.
        for (var status : List.of("UNPAID", "PAID", "VOID")) {
            assertThat(asha.get(expenses + "?status=" + status).<List<String>>json("$.expenses[*].status"))
                    .containsOnly(status);
        }
        assertThat(asha.get(expenses).<List<String>>json("$.expenses[?(@.overdue == true)].amount"))
                .containsExactly("1.00");
        assertThat(asha.get(expenses + "?status=WRONG").status()).isEqualTo(400);
    }

    @Test
    void listsFiftyAtATimeNewestFirst() {
        for (int i = 1; i <= 51; i++) {
            unpaid(String.valueOf(i));
        }
        create(asha, expenses, expense(rent, "Old", "99", null).replace("2026-12-01", "2026-11-01"));
        var first = asha.get(expenses);
        assertThat(first.<List<String>>json("$.expenses[*].amount")).hasSize(50).startsWith("51.00", "50.00");
        assertThat(first.<Boolean>json("$.hasMore")).isTrue();
        assertThat(amounts("?page=1")).containsExactly("1.00", "99.00");
    }

    // Categories

    @Test
    void everyBusinessStartsWithTheSameCategories() throws Exception {
        List<String> names = asha.get(categoriesOf(shop)).json("$[*].name");
        assertThat(names).hasSize(12).contains("Rent", "Salaries", "Travel", "Other");
        // The migration gives the same list to businesses that already existed.
        var migration = new ClassPathResource("db/migration/V8__expenses.sql").getContentAsString(StandardCharsets.UTF_8);
        assertThat(names).allSatisfy(name -> assertThat(migration).contains("('" + name + "')"));
        assertThat(migration.split("\\('[A-Z][a-z]", -1)).hasSize(names.size() + 1);
    }

    @Test
    void aBusinessIsNotCreatedWithoutItsCategories() throws SQLException {
        TestDatabase.execute(postgres, "ALTER TABLE expense_categories ADD CONSTRAINT break_it"
                + " CHECK (name <> 'Travel') NOT VALID");
        try {
            assertThat(asha.post(ORGANIZATIONS, details("Broken")).status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE expense_categories DROP CONSTRAINT break_it");
        }
        assertThat(count("organizations")).isEqualTo(1);
    }

    @Test
    void addsArchivesAndRestoresCategories() {
        var path = categoriesOf(shop);
        var id = create(asha, path, "{\"name\": \" Festival gifts \"}");
        assertThat(change("category")).isEqualTo("Festival gifts");
        assertFieldError(asha.post(path, "{\"name\": \"FESTIVAL gifts\"}"), "name");
        assertFieldError(asha.post(path, "{\"name\": \" \"}"), "name");

        assertThat(asha.post(path + "/" + id + "/archive", "").<Boolean>json("$.archived")).isTrue();
        asha.post(path + "/" + id + "/archive", "");
        assertThat(asha.get(path).<List<String>>json("$[*].name")).last().isEqualTo("Festival gifts");
        assertThat(asha.post(path + "/" + id + "/restore", "").<Boolean>json("$.archived")).isFalse();
        assertThat(actions()).startsWith("EXPENSE_CATEGORY_RESTORED", "EXPENSE_CATEGORY_ARCHIVED",
                "EXPENSE_CATEGORY_CREATED", "ORGANIZATION_CREATED");
        assertThat(create(asha, categoriesOf(createBusiness(asha, "Other")), "{\"name\": \"Festival gifts\"}"))
                .isNotNull();
    }

    // Database rules

    @Test
    void theDatabaseProtectsPaidVoidAndForeignRecords() {
        var paid = UUID.fromString(create(asha, expenses, expense(rent, "Tea", "40", paidOn("2026-12-02"))));
        var open = UUID.fromString(unpaid("50"));
        var other = createBusiness(asha, "Other");
        var foreignCategory = UUID.fromString(categoryId(asha, other, "Rent"));
        var foreignVendor = UUID.fromString(createContact(asha, other, contact("Foreign", false, true, "27", null)));

        assertRefused("Paid and void", "UPDATE expenses SET amount = 41 WHERE id = ?", paid);
        assertRefused("fk_expenses_category", "UPDATE expenses SET category_id = ? WHERE id = ?", foreignCategory, open);
        assertRefused("fk_expenses_vendor", "UPDATE expenses SET vendor_id = ? WHERE id = ?", foreignVendor, open);

        var insert = "INSERT INTO expense_payments (id, organization_id, expense_id, amount, paid_on, method,"
                + " recorded_by, recorded_at) SELECT uuidv7(), ?, ?, ?, '2026-12-02', 'UPI', id, now() FROM users";
        assertRefused("full amount", insert, shop, open, 49);
        assertRefused("fk_expense_payments_expense", insert, other, open, 50);
        assertRefused("uq_expense_payments_one_active", insert, shop, paid, 40);

        assertRefused("only be reversed", "UPDATE expense_payments SET paid_on = '2026-12-03'");
        asha.post(expenses + "/" + paid + "/reopen", correction(0, "Bounced"));
        assertRefused("only be reversed", "UPDATE expense_payments SET reversal_reason = 'Other'");

        asha.post(expenses + "/" + open + "/void", correction(0, "Mistake"));
        assertRefused("Paid and void", "UPDATE expenses SET voided_at = NULL, voided_by = NULL, void_reason = NULL"
                + " WHERE id = ?", open);
        assertRefused("full amount", insert, shop, open, 50);
        for (var table : List.of("expenses", "expense_payments", "expense_categories")) {
            assertRefused("permission denied", "DELETE FROM " + table);
        }
    }

    private String unpaid(String amount) {
        return create(asha, expenses, expense(rent, "Tea", amount, null));
    }

    private String due(String amount, LocalDate due) {
        return create(asha, expenses, expense(rent, "Due", amount, null).replace("2026-12-01", "2026-03-01")
                .replace("2026-12-15", due.toString()));
    }

    private String withVendor(String vendorId) {
        return expense(rent, "Tea", "40", null).replace("\"vendorId\": null", "\"vendorId\": \"" + vendorId + "\"");
    }

    private interface Request {
        Browser.Response send(int index);
    }

    private static List<Browser.Response> atOnce(int count, Request request) throws Exception {
        try (var pool = Executors.newFixedThreadPool(count)) {
            return pool.invokeAll(IntStream.range(0, count)
                    .<Callable<Browser.Response>>mapToObj(i -> () -> request.send(i)).toList()).stream()
                    .map(f -> f.resultNow()).toList();
        }
    }

    private static List<Integer> statuses(List<Browser.Response> responses) {
        return responses.stream().map(Browser.Response::status).sorted().toList();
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

    private List<String> amounts(String query) {
        return asha.get(expenses + query).json("$.expenses[*].amount");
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

    /** A new value in the latest event. */
    private String change(String field) {
        return events().json("$.events[0].changes." + field + ".after");
    }
}
