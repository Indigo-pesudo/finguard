package com.finguard.imports;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.expenses.ExpenseApi.categoriesOf;
import static com.finguard.expenses.ExpenseApi.categoryId;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import com.finguard.shared.BusinessDates;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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

/** Files through the real API, up to the saved contacts and expenses. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ImportIntegrationTest {

    private static final String CONTACTS = "Name,Type,State,GSTIN,Address\n";
    private static final String EXPENSES =
            "Expense date,Category,Description,Amount,Vendor,Due date,Paid on,Paid by,Reference\n";
    private static final String GSTIN = "27AAPFU0939F1ZV";

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
    }

    // Contacts

    @Test
    void importsContactsAsIfTheyWereTypedIn() {
        var file = CONTACTS + "रवि स्टोर्स,customer,Maharashtra," + GSTIN.toLowerCase() + ",\"1 Main Road,\nPune\"\n"
                + "=HYPERLINK(1),VENDOR,7,,\nBoth ways,Both,jammu & kashmir,,\n";
        var check = check(contactsOf(shop), file);
        assertThat(statuses(check)).containsExactly("READY", "READY", "READY");
        assertThat(check.<List<Integer>>json("$.rows[*].row")).containsExactly(2, 3, 4);
        assertThat(check.<List<String>>json("$.rows[0].details")).containsExactly("customer", "Maharashtra",
                GSTIN.toLowerCase());
        assertThat(count("contacts")).isZero();

        var result = run(contactsOf(shop), file, 3);
        assertThat(result.status()).as(result.body()).isEqualTo(200);
        assertThat(result.<Map<String, Integer>>json("$")).isEqualTo(Map.of("added", 3, "leftOut", 0));
        assertThat(jdbc.queryForList("SELECT concat_ws('|', name, customer, vendor, state_code, gstin, address) "
                + "FROM contacts ORDER BY state_code DESC", String.class)).containsExactly(
                "रवि स्टोर्स|t|f|27|" + GSTIN + "|1 Main Road,\nPune", "=HYPERLINK(1)|f|t|07", "Both ways|t|t|01");

        var events = asha.get(ORGANIZATIONS + "/" + shop + "/audit-events");
        assertThat(events.<List<String>>json("$.events[0:4].action")).containsExactly("CONTACTS_IMPORTED",
                "CONTACT_CREATED", "CONTACT_CREATED", "CONTACT_CREATED");
        assertThat(events.<Integer>json("$.events[0].changes.rowsAdded.after")).isEqualTo(3);
    }

    @Test
    void saysWhichContactsAreWrongAndImportsNoneOfThem() {
        var file = CONTACTS + "Good,Customer,27,,\n,Friend,Atlantis,,\nBad number,Vendor,27,27AAPFU0939F1ZX,\n"
                + "Other state,Vendor,29," + GSTIN + ",\n" + "x".repeat(201) + ",Vendor,27,,\n";
        var check = check(contactsOf(shop), file);
        assertThat(statuses(check)).containsExactly("READY", "WRONG", "WRONG", "WRONG", "WRONG");
        assertThat(check.<Integer>json("$.ready")).isEqualTo(1);
        assertThat(check.<Integer>json("$.wrong")).isEqualTo(4);
        assertThat(problems(check, 1)).containsOnlyKeys("Name", "Type", "State");
        assertThat(problems(check, 2)).containsEntry("GSTIN", "This is not a valid GSTIN. Check for typing mistakes.");
        assertThat(problems(check, 3)).containsEntry("GSTIN", "This GSTIN belongs to a different state.");
        assertThat(problems(check, 4)).containsOnlyKeys("Name");
        for (int rows : new int[] {1, 5}) {
            var refused = run(contactsOf(shop), file, rows);
            assertThat(refused.status()).isEqualTo(422);
            assertThat(refused.<String>json("$.code")).isEqualTo("IMPORT_HAS_ERRORS");
        }
        assertThat(count("contacts")).isZero();
        assertThat(count("imports")).isZero();
    }

    @Test
    void leavesPossibleDuplicateContactsOutUnlessTheyAreChosen() {
        createContact(asha, shop, contact("Ravi Stores", true, false, "27", GSTIN));
        var old = createContact(asha, shop, contact("Old friend", true, false, "27", null));
        assertThat(asha.post(contactsOf(shop) + "/" + old + "/archive", "").status()).isEqualTo(200);
        var file = CONTACTS + "ravi  STORES,Vendor,27,,\nBranch,Customer,27," + GSTIN + ",\nOld Friend,Customer,27,,\n"
                + "New,Customer,27,,\nNEW,Vendor,27,,\n";
        var check = check(contactsOf(shop), file);
        assertThat(statuses(check)).containsExactly("DUPLICATE", "DUPLICATE", "DUPLICATE", "READY", "DUPLICATE");
        assertThat(check.<List<String>>json("$.rows[*].duplicate")).containsExactly(
                "Your contact “Ravi Stores” has the same name.", "Your contact “Ravi Stores” has the same GSTIN.",
                "Your contact “Old friend”, which is archived, has the same name.", null,
                "Row 5 of this file has the same name.");
        var result = run(contactsOf(shop), file, 2, "3");
        assertThat(result.<Map<String, Integer>>json("$")).isEqualTo(Map.of("added", 2, "leftOut", 3));
        assertThat(asha.get(contactsOf(shop)).<List<String>>json("$.contacts[*].name"))
                .containsExactly("Branch", "New", "Ravi Stores");
    }

    // Expenses

    @Test
    void importsPaidAndUnpaidExpenses() {
        createContact(asha, shop, contact("Paper Mart", false, true, "27", null));
        var file = EXPENSES + "2026-10-01,rent,October,12000.5,,5/10/2026,03-10-2026,bank transfer,UTR-1\n"
                + "1/2/2026,Office supplies,\"Paper, A4\",700,PAPER mart,,,,\n";
        var check = check(expensesOf(shop), file);
        assertThat(statuses(check)).containsExactly("READY", "READY");
        assertThat(check.<List<String>>json("$.rows[*].amount")).containsExactly("12000.50", "700.00");
        // The day comes first.
        assertThat(check.<List<String>>json("$.rows[*].date")).containsExactly("2026-10-01", "2026-02-01");
        assertThat(check.<List<String>>json("$.rows[1].details"))
                .containsExactly("Office supplies", "PAPER mart", "Unpaid");
        assertThat(run(expensesOf(shop), file, 2).status()).isEqualTo(200);
        assertThat(jdbc.queryForList("""
                SELECT concat_ws('|', c.name, e.description, e.amount, v.name, e.expense_date, e.due_date, p.amount,
                    p.paid_on, p.method, p.reference)
                FROM expenses e JOIN expense_categories c ON c.id = e.category_id LEFT JOIN contacts v ON v.id = e.vendor_id
                LEFT JOIN expense_payments p ON p.expense_id = e.id ORDER BY e.expense_date""", String.class))
                .containsExactly("Office supplies|Paper, A4|700.00|Paper Mart|2026-02-01|2026-02-01",
                        "Rent|October|12000.50|2026-10-01|2026-10-05|12000.50|2026-10-03|BANK_TRANSFER|UTR-1");
        // The dashboard sees them like any other expense.
        assertThat(asha.get(ORGANIZATIONS + "/" + shop + "/reports/spending?from=2026-01-01&to=2026-12-31")
                .<String>json("$.total")).isEqualTo("12700.50");
    }

    @Test
    void explainsEachWrongExpense() {
        createContact(asha, shop, contact("Buyer", true, false, "27", null));
        createContact(asha, shop, contact("Twin", false, true, "27", null));
        createContact(asha, shop, contact("Twin", false, true, "27", null));
        var gone = createContact(asha, shop, contact("Gone", false, true, "27", null));
        asha.post(contactsOf(shop) + "/" + gone + "/archive", "");
        asha.post(categoriesOf(shop) + "/" + categoryId(asha, shop, "Travel") + "/archive", "");
        var check = check(expensesOf(shop), EXPENSES
                + ",,,,,,,,\n"
                + "12/31/2026,Holidays,Trip,\"1,200\",Nobody,31/02/2026,soon,Barter,\n"
                + "2099-01-01,Rent,Future,1,,,,,\n"
                + "1999-01-01,Rent,Past,1,,,,,\n"
                + "2026-10-02,Rent,Due before,1,,2026-10-01,,,\n"
                + "2026-10-02,Rent,Zero,0,Buyer,,,,\n"
                + "2026-10-02,Rent,Zero,0.00,,,,,\n"
                + "2026-10-02,Travel,Archived,1,Gone,,,,\n"
                + "2026-10-02,Rent,Twins,1,Twin,,,,\n"
                + "2026-10-02,Rent,No method,1,,,2026-10-02,,\n"
                + "2026-10-02,Rent,No date,1,,,,Cash,\n"
                + "2026-10-02,Rent,Only a reference,1,,,,,R-1\n"
                + "2026-10-02,,,,,,,,\n");
        assertThat(statuses(check)).hasSize(12).containsOnly("WRONG");
        assertThat(check.<Integer>json("$.rows[0].row")).isEqualTo(3);
        assertThat(problems(check, 0)).containsOnlyKeys("Expense date", "Category", "Amount", "Vendor", "Due date",
                "Paid on", "Paid by");
        assertThat(check.<List<String>>json("$.rows[0].problems[?(@.column == 'Amount')].value"))
                .containsExactly("1,200");
        assertThat(problems(check, 1)).containsEntry("Expense date", "The expense date cannot be in the future.");
        assertThat(problems(check, 2)).containsEntry("Expense date", "Check the year of this date.");
        assertThat(problems(check, 3)).containsOnlyKeys("Due date");
        assertThat(problems(check, 4)).containsEntry("Vendor",
                "This contact is not a vendor. Change it under Contacts first.");
        assertThat(problems(check, 5)).containsEntry("Amount", "The amount must be above 0.");
        assertThat(problems(check, 6)).containsOnlyKeys("Category", "Vendor");
        assertThat(problems(check, 7).get("Vendor")).contains("more than one vendor");
        assertThat(problems(check, 8)).containsOnlyKeys("Paid by");
        assertThat(problems(check, 9)).containsOnlyKeys("Paid on");
        assertThat(problems(check, 10)).containsOnlyKeys("Paid on", "Paid by");
        assertThat(problems(check, 11)).containsOnlyKeys("Category", "Description", "Amount");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM expense_categories WHERE name = 'Holidays'",
                Integer.class)).isZero();
    }

    @Test
    void findsPossibleDuplicateExpensesButIgnoresVoidOnes() {
        var rent = categoryId(asha, shop, "Rent");
        create(asha, expensesOf(shop), expense(rent, "December", "100", null));
        var wrong = create(asha, expensesOf(shop), expense(rent, "Mistake", "100", null));
        asha.post(expensesOf(shop) + "/" + wrong + "/void", correction(0, "Mistake"));
        var file = EXPENSES + "2026-12-01,Other,DECEMBER,100.00,,,,,\n2026-12-01,Rent,Mistake,100,,,,,\n"
                + "2026-12-02,Rent,December,100,,,,,\n2026-12-02,Rent,December,100,,,,,\n";
        var check = check(expensesOf(shop), file);
        assertThat(statuses(check)).containsExactly("DUPLICATE", "READY", "READY", "DUPLICATE");
        assertThat(check.<String>json("$.rows[3].duplicate")).isEqualTo("Row 4 of this file is the same expense.");
        assertThat(run(expensesOf(shop), file, 3, "5").<Map<String, Integer>>json("$"))
                .isEqualTo(Map.of("added", 3, "leftOut", 1));
    }

    @Test
    void importedExpensesCanRaiseAlerts() {
        createContact(asha, shop, contact("Paper Mart", false, true, "27", null));
        var today = BusinessDates.today(Clock.systemUTC());
        var file = EXPENSES + today + ",Rent,Paper,50,Paper Mart,,,,\n" + today + ",Rent,Paper again,50,Paper Mart,,,,\n";
        assertThat(run(expensesOf(shop), file, 2).status()).isEqualTo(200);
        assertThat(asha.post(ORGANIZATIONS + "/" + shop + "/alerts/check", "").<Integer>json("$.raised")).isEqualTo(1);
    }

    // Once, and completely or not at all

    @Test
    void theSameImportSentAgainOrAtOnceIsSavedOnce() {
        var file = CONTACTS + "Ravi,Customer,27,,\nMeera,Customer,27,,\n";
        var key = UUID.randomUUID().toString();
        var answers = IntStream.range(0, 5).mapToObj(i -> CompletableFuture.supplyAsync(() ->
                upload(contactsOf(shop), file, key, 2, ""))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(answers).allSatisfy(a -> {
            assertThat(a.status()).as(a.body()).isEqualTo(200);
            assertThat(a.<Integer>json("$.added")).isEqualTo(2);
        });
        assertThat(count("contacts")).isEqualTo(2);
        assertThat(count("imports")).isEqualTo(1);
        var other = upload(contactsOf(shop), CONTACTS + "Asha,Customer,27,,\n", key, 1, "");
        assertThat(other.status()).isEqualTo(409);
        assertThat(other.<String>json("$.code")).isEqualTo("IDEMPOTENCY_KEY_USED");
    }

    @Test
    void twoPeopleImportingTheSameFileAtOnceDoNotImportItTwice() {
        var file = CONTACTS + "Ravi,Customer,27,,\nMeera,Customer,27,,\n";
        var answers = IntStream.range(0, 4).mapToObj(i -> CompletableFuture.supplyAsync(() ->
                run(contactsOf(shop), file, 2))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(answers).extracting(Browser.Response::status).containsExactlyInAnyOrder(200, 409, 409, 409);
        assertThat(count("contacts")).isEqualTo(2);
        var nothing = run(contactsOf(shop), file, 0);
        assertThat(nothing.status()).isEqualTo(400);
        assertThat(nothing.<String>json("$.errors.file")).isEqualTo("There is nothing to import.");
    }

    @Test
    void nothingIsSavedWhenTheLastStepFails() throws SQLException {
        TestDatabase.execute(postgres,
                "ALTER TABLE audit_events ADD CONSTRAINT break_it CHECK (action <> 'CONTACTS_IMPORTED') NOT VALID");
        try {
            assertThat(run(contactsOf(shop), CONTACTS + "Ravi,Customer,27,,\n", 1).status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertThat(count("contacts")).isZero();
        assertThat(count("imports")).isZero();
    }

    // Files

    @Test
    void theTemplateCanBeFilledInAndImported() {
        for (var path : List.of(contactsOf(shop), expensesOf(shop))) {
            var template = asha.get(path + "/import/template");
            assertThat(template.status()).isEqualTo(200);
            assertThat(template.raw().headers().firstValue("Content-Type")).hasValue("text/csv;charset=UTF-8");
            assertThat(template.raw().headers().firstValue("Content-Disposition").orElseThrow())
                    .startsWith("attachment;").contains("-template.csv");
            assertThat(template.body()).startsWith("\uFEFF");
            var empty = check(path, template.body());
            assertThat(empty.status()).isEqualTo(400);
            assertThat(empty.<String>json("$.errors.file")).isEqualTo("The file has headings but no rows.");
            assertThat(statuses(check(path, template.body() + "Something\r\n"))).containsExactly("WRONG");
        }
    }

    @Test
    void refusesFilesThatAreTooLarge() {
        var row = "Ravi,Customer,27,," + "x".repeat(1100) + "\n";
        var fits = check(contactsOf(shop), CONTACTS + row.repeat(900));
        assertThat(fits.status()).isEqualTo(200);
        for (int rows : new int[] {950, 1100}) {
            var refused = check(contactsOf(shop), CONTACTS + row.repeat(rows));
            assertThat(refused.status()).isEqualTo(413);
            assertThat(refused.<String>json("$.code")).isEqualTo("FILE_TOO_LARGE");
        }
        assertThat(asha.post(contactsOf(shop) + "/import/check", "{}").status()).isEqualTo(415);
    }

    @Test
    void aThousandExpensesFitInOneRequest() {
        var file = new StringBuilder(EXPENSES);
        for (int i = 0; i < 1000; i++) {
            file.append("2026-10-01,Rent,Bill ").append(i).append(",1.10,,,2026-10-02,UPI,\n");
        }
        var start = System.nanoTime();
        assertThat(run(expensesOf(shop), file.toString(), 1000).status()).isEqualTo(200);
        var seconds = (System.nanoTime() - start) / 1e9;
        // Nginx gives up after 60 seconds.
        assertThat(seconds).as("seconds").isLessThan(45);
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM expense_payments", String.class)).isEqualTo("1100.00");
    }

    private Browser.Response check(String path, String file) {
        return asha.upload(path + "/import/check", file.getBytes(StandardCharsets.UTF_8), UUID.randomUUID().toString());
    }

    private Browser.Response run(String path, String file, int rows, String... include) {
        return upload(path, file, UUID.randomUUID().toString(), rows, String.join(",", include));
    }

    private Browser.Response upload(String path, String file, String key, int rows, String include) {
        return asha.upload(path + "/import", file.getBytes(StandardCharsets.UTF_8), key, "rows", String.valueOf(rows),
                "include", include);
    }

    private static List<String> statuses(Browser.Response check) {
        assertThat(check.status()).as(check.body()).isEqualTo(200);
        return check.json("$.rows[*].status");
    }

    /** Messages by column. */
    private static Map<String, String> problems(Browser.Response check, int index) {
        var problems = new HashMap<String, String>();
        check.<List<Map<String, String>>>json("$.rows[" + index + "].problems")
                .forEach(p -> problems.put(p.get("column"), p.get("message")));
        return problems;
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
