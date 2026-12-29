package com.finguard.organization;

import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.expenses.ExpenseApi.budget;
import static com.finguard.expenses.ExpenseApi.budgetsOf;
import static com.finguard.expenses.ExpenseApi.categoriesOf;
import static com.finguard.expenses.ExpenseApi.correction;
import static com.finguard.expenses.ExpenseApi.expense;
import static com.finguard.expenses.ExpenseApi.expensesOf;
import static com.finguard.expenses.ExpenseApi.link;
import static com.finguard.expenses.ExpenseApi.markPaid;
import static com.finguard.expenses.ExpenseApi.paidOn;
import static com.finguard.expenses.ExpenseApi.recurring;
import static com.finguard.expenses.ExpenseApi.recurringOf;
import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.invoicing.InvoiceApi.credit;
import static com.finguard.invoicing.InvoiceApi.invoice;
import static com.finguard.invoicing.InvoiceApi.invoicesOf;
import static com.finguard.invoicing.InvoiceApi.issue;
import static com.finguard.invoicing.InvoiceApi.issueBody;
import static com.finguard.invoicing.InvoiceApi.line;
import static com.finguard.invoicing.InvoiceApi.payment;
import static com.finguard.invoicing.InvoiceApi.paymentsOf;
import static com.finguard.invoicing.InvoiceApi.taxRate;
import static com.finguard.invoicing.InvoiceApi.taxRatesOf;
import static com.finguard.invoicing.InvoiceApi.tds;
import static com.finguard.invoicing.InvoiceApi.voidBody;
import static com.finguard.organization.BusinessApi.addMember;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.details;
import static com.finguard.organization.BusinessApi.member;
import static com.finguard.organization.BusinessApi.register;
import static com.finguard.organization.BusinessApi.userId;
import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The two-business suite. Every endpoint of a business must be in {@link #ENDPOINTS}; the build fails
 * if one is missing. Each is tried by every role, by outsiders, and with another business's records.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TenantAccessTest {

    private static final String BASE = "/api/v1/organizations/{organizationId}";
    private static final String EVERYONE = "OWNER ACCOUNTANT VIEWER";

    /** {@code success} is the answer for allowed roles. Placeholders are filled from {@link Records}. */
    private record Endpoint(String method, String path, String roles, int success, String body) {

        String name() {
            return method + " " + path.split("\\?")[0].replace("readyId", "invoiceId").replace("issuedId", "invoiceId")
                    .replace("creditableId", "invoiceId").replace("overdueId", "invoiceId")
                    .replace("unpaidId", "expenseId").replace("paidId", "expenseId").replace("wrongId", "expenseId")
                    .replace("billId", "expenseId");
        }
    }

    private static final String PERIOD = "?from=2026-12-01&to=2026-12-31";
    private static final String DRAFT = invoice("{contactId}", line("Paper", "1", "100", null));

    private static final List<Endpoint> ENDPOINTS = List.of(
            new Endpoint("GET", BASE, EVERYONE, 200, ""),
            new Endpoint("PUT", BASE, "OWNER", 200, details("Renamed")),
            new Endpoint("GET", BASE + "/members", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/members", "OWNER", 201, member("Newcomer", "VIEWER")),
            new Endpoint("PUT", BASE + "/members/{userId}", "OWNER", 200, "{\"role\": \"VIEWER\"}"),
            new Endpoint("DELETE", BASE + "/members/{userId}", "OWNER", 204, ""),
            new Endpoint("GET", BASE + "/audit-events", "OWNER", 200, ""),
            new Endpoint("GET", BASE + "/contacts", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/contacts", "OWNER ACCOUNTANT", 201, customer("New contact")),
            new Endpoint("GET", BASE + "/contacts/{contactId}", EVERYONE, 200, ""),
            new Endpoint("PUT", BASE + "/contacts/{contactId}", "OWNER ACCOUNTANT", 200, customer("Changed")),
            new Endpoint("POST", BASE + "/contacts/{contactId}/archive", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/contacts/{contactId}/restore", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("GET", BASE + "/contacts/import/template", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/contacts/import/check", "OWNER ACCOUNTANT", 200, "Name,Type,State\nImported {alertId},Vendor,27"),
            new Endpoint("POST", BASE + "/contacts/import", "OWNER ACCOUNTANT", 200, "Name,Type,State\nImported {alertId},Vendor,27"),
            new Endpoint("GET", BASE + "/tax-rates", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/tax-rates", "OWNER", 201, taxRate("GST 5%", "5")),
            new Endpoint("POST", BASE + "/tax-rates/{taxRateId}/retire", "OWNER", 200, ""),
            new Endpoint("GET", BASE + "/invoices", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/invoices", "OWNER ACCOUNTANT", 201, DRAFT),
            new Endpoint("GET", BASE + "/invoices/{invoiceId}", EVERYONE, 200, ""),
            new Endpoint("PUT", BASE + "/invoices/{invoiceId}", "OWNER ACCOUNTANT", 200, DRAFT),
            // Version 1, because the line above has just changed it.
            new Endpoint("DELETE", BASE + "/invoices/{invoiceId}?version=1", "OWNER ACCOUNTANT", 204, ""),
            new Endpoint("POST", BASE + "/invoices/{readyId}/issue", "OWNER ACCOUNTANT", 200, issueBody(0, "1.00")),
            new Endpoint("POST", BASE + "/invoices/{issuedId}/void", "OWNER", 200, voidBody(1, "Wrong customer")),
            new Endpoint("GET", BASE + "/invoices/{creditableId}/credit-notes", EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/invoices/{creditableId}/creditable", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/invoices/{creditableId}/credit-notes/preview", "OWNER ACCOUNTANT", 200,
                    credit(null, 1, "1")),
            new Endpoint("POST", BASE + "/invoices/{creditableId}/credit-notes", "OWNER ACCOUNTANT", 201,
                    credit("1.00", 1, "1")),
            new Endpoint("GET", BASE + "/credit-notes/{creditNoteId}", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/credit-notes/{creditNoteId}/void", "OWNER", 200, "{\"reason\": \"Mistake\"}"),
            new Endpoint("GET", BASE + "/payments", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/payments", "OWNER ACCOUNTANT", 201,
                    payment("{contactId}", "1", "{payableId}", "1")),
            new Endpoint("GET", BASE + "/payments/{paymentId}", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/payments/{paymentId}/reverse", "OWNER", 200, "{\"reason\": \"Bounced\"}"),
            new Endpoint("GET", BASE + "/tds-deductions?financialYear=2026", EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/invoices/{overdueId}/tds-deductions", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/invoices/{overdueId}/tds-deductions", "OWNER ACCOUNTANT", 201,
                    tds("2026-12-02", "0.01")),
            new Endpoint("POST", BASE + "/tds-deductions/{deductionId}/reverse", "OWNER", 200, "{\"reason\": \"Mistake\"}"),
            new Endpoint("GET", BASE + "/expense-categories", EVERYONE, 200, ""),
            // Named after a contact, because names must be unique.
            new Endpoint("POST", BASE + "/expense-categories", "OWNER ACCOUNTANT", 201, "{\"name\": \"{contactId}\"}"),
            new Endpoint("POST", BASE + "/expense-categories/{categoryId}/archive", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/expense-categories/{categoryId}/restore", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("GET", BASE + "/budgets?month=2026-12-01", EVERYONE, 200, ""),
            // Far away, because the limits of past months cannot change.
            new Endpoint("PUT", BASE + "/budgets/{categoryId}", "OWNER", 200, budget("2099-01-01", "5")),
            new Endpoint("GET", BASE + "/expenses", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/expenses", "OWNER ACCOUNTANT", 201,
                    expense("{categoryId}", "New", "1", null)),
            new Endpoint("GET", BASE + "/expenses/{expenseId}", EVERYONE, 200, ""),
            new Endpoint("PUT", BASE + "/expenses/{expenseId}", "OWNER ACCOUNTANT", 200,
                    expense("{categoryId}", "Changed", "1", null)),
            new Endpoint("POST", BASE + "/expenses/{unpaidId}/mark-paid", "OWNER ACCOUNTANT", 200,
                    markPaid(0, "2026-12-02")),
            new Endpoint("POST", BASE + "/expenses/{paidId}/reopen", "OWNER", 200, correction(0, "Bounced")),
            new Endpoint("POST", BASE + "/expenses/{wrongId}/void", "OWNER", 200, correction(0, "Mistake")),
            new Endpoint("PUT", BASE + "/expenses/{billId}/recurring", "OWNER ACCOUNTANT", 200,
                    link("{recurringExpenseId}", null)),
            new Endpoint("GET", BASE + "/expenses/import/template", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/expenses/import/check", "OWNER ACCOUNTANT", 200, "Expense date,Category,Description,Amount\n2026-12-01,Rent,Imported {alertId},1"),
            new Endpoint("POST", BASE + "/expenses/import", "OWNER ACCOUNTANT", 200, "Expense date,Category,Description,Amount\n2026-12-01,Rent,Imported {alertId},1"),
            new Endpoint("GET", BASE + "/recurring-expenses", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/recurring-expenses", "OWNER ACCOUNTANT", 201,
                    recurring("{categoryId}", "New", "1", "MONTHLY", "2026-12-05")),
            new Endpoint("GET", BASE + "/recurring-expenses/{recurringExpenseId}", EVERYONE, 200, ""),
            new Endpoint("PUT", BASE + "/recurring-expenses/{recurringExpenseId}", "OWNER ACCOUNTANT", 200,
                    recurring("{categoryId}", "Changed", "1", "MONTHLY", "2026-12-05")),
            new Endpoint("GET", BASE + "/recurring-expenses/{recurringExpenseId}/expenses", EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/cash-balances", EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/forecast", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/cash-balances", "OWNER ACCOUNTANT", 201,
                    "{\"balanceOn\": \"2026-12-01\", \"amount\": \"1\"}"),
            new Endpoint("GET", BASE + "/reports/summary" + PERIOD, EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/reports/receivables-aging", EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/reports/spending" + PERIOD, EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/reports/corrections" + PERIOD, EVERYONE, 200, ""),
            new Endpoint("GET", BASE + "/alerts", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/alerts/{alertId}/dismiss", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("POST", BASE + "/alerts/check", "OWNER ACCOUNTANT", 200, ""),
            new Endpoint("GET", BASE + "/alerts/limits", EVERYONE, 200, ""),
            new Endpoint("PUT", BASE + "/alerts/limits", "OWNER", 200, """
                    {"largeMultiple": "3", "largeMinHistory": "8", "increasePercentage": "50",
                     "increaseMinAmount": "5000", "delayMinLate": "3", "delayInvoices": "5", "delayDays": "7",
                     "duplicateDays": "3"}"""));

    /** Existing records of one business, for the placeholders in the paths. */
    private record Records(String userId, String contactId, String taxRateId, String invoiceId, String readyId,
            String issuedId, String payableId, String paymentId, String categoryId, String expenseId,
            String unpaidId, String paidId, String wrongId, String alertId,
            String billId, String recurringExpenseId, String creditableId, String creditNoteId,
            String overdueId, String deductionId) {

        String fillIn(String text) {
            return text.replace("{userId}", userId).replace("{contactId}", contactId)
                    .replace("{taxRateId}", taxRateId).replace("{invoiceId}", invoiceId)
                    .replace("{readyId}", readyId).replace("{issuedId}", issuedId)
                    .replace("{payableId}", payableId).replace("{paymentId}", paymentId)
                    .replace("{categoryId}", categoryId).replace("{expenseId}", expenseId)
                    .replace("{unpaidId}", unpaidId).replace("{paidId}", paidId).replace("{wrongId}", wrongId)
                    .replace("{alertId}", alertId).replace("{billId}", billId)
                    .replace("{recurringExpenseId}", recurringExpenseId)
                    .replace("{creditableId}", creditableId).replace("{creditNoteId}", creditNoteId)
                    .replace("{overdueId}", overdueId).replace("{deductionId}", deductionId);
        }
    }

    private static Records createRecords(Browser owner, UUID organizationId, String userId, String name) {
        var contactId = createContact(owner, organizationId, customer("Contact " + name));
        var draft = invoice(contactId, line("Item " + name, "1", "1", null));
        var issuedId = create(owner, invoicesOf(organizationId), draft);
        assertThat(issue(owner, organizationId, issuedId, "1.00").status()).isEqualTo(200);
        var payableId = create(owner, invoicesOf(organizationId),
                invoice(contactId, line("Item " + name, "2", "1", null)));
        assertThat(issue(owner, organizationId, payableId, "2.00").status()).isEqualTo(200);
        var creditableId = create(owner, invoicesOf(organizationId),
                invoice(contactId, line("Item " + name, "3", "1", null)));
        assertThat(issue(owner, organizationId, creditableId, "3.00").status()).isEqualTo(200);
        // Overdue, so checking raises an alert.
        var overdueId = create(owner, invoicesOf(organizationId),
                draft.replace("2026-12-27", "2026-03-31").replace("2027-01-26", "2026-04-30"));
        assertThat(issue(owner, organizationId, overdueId, "1.00").status()).isEqualTo(200);
        assertThat(owner.post(alertsOf(organizationId) + "/check", "").status()).isEqualTo(200);
        var alertId = owner.get(alertsOf(organizationId))
                .<List<String>>json("$.alerts[?(@.recordId == '" + overdueId + "')].id").getFirst();
        var categoryId = create(owner, categoriesOf(organizationId), "{\"name\": \"Category " + name + "\"}");
        var unpaid = expense(categoryId, "Expense " + name, "1", null);
        return new Records(userId, contactId,
                create(owner, taxRatesOf(organizationId), taxRate("Rate " + name, "18")),
                create(owner, invoicesOf(organizationId), draft), create(owner, invoicesOf(organizationId), draft),
                issuedId, payableId,
                create(owner, paymentsOf(organizationId), payment(contactId, "1", payableId, "1")), categoryId,
                create(owner, expensesOf(organizationId), unpaid), create(owner, expensesOf(organizationId), unpaid),
                create(owner, expensesOf(organizationId),
                        expense(categoryId, "Expense " + name, "1", paidOn("2026-12-02"))),
                create(owner, expensesOf(organizationId), unpaid), alertId,
                create(owner, expensesOf(organizationId),
                        expense(categoryId, "Expense " + name, "1", paidOn("2026-12-02"))),
                create(owner, recurringOf(organizationId),
                        recurring(categoryId, "Recurring " + name, "1", "MONTHLY", "2026-12-05")),
                creditableId, create(owner, invoicesOf(organizationId) + "/" + creditableId + "/credit-notes",
                        credit("1.00", 1, "1")),
                overdueId, create(owner, invoicesOf(organizationId) + "/" + overdueId + "/tds-deductions",
                        tds("2026-12-02", "0.01")));
    }

    private static String alertsOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/alerts";
    }

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    RequestMappingHandlerMapping requestMappingHandlerMapping;

    private Browser ownerA;
    private Browser ownerB;
    private UUID businessA;
    private UUID businessB;
    private Map<String, Browser> rolesInA;
    private Records recordsOfA;
    private Records recordsOfB;

    @BeforeEach
    void twoBusinesses() throws SQLException {
        TestDatabase.clear(postgres);
        ownerA = register(port, "OwnerA");
        ownerB = register(port, "OwnerB");
        var accountant = register(port, "Accountant");
        var viewer = register(port, "Viewer");
        var targetA = userId(register(port, "TargetA"));
        var targetB = userId(register(port, "TargetB"));
        register(port, "Newcomer");

        businessA = createBusiness(ownerA, "Business A");
        businessB = createBusiness(ownerB, "Business B");
        addMember(ownerA, businessA, "Accountant", "ACCOUNTANT");
        addMember(ownerA, businessA, "Viewer", "VIEWER");
        addMember(ownerA, businessA, "TargetA", "ACCOUNTANT");
        addMember(ownerB, businessB, "TargetB", "ACCOUNTANT");
        recordsOfA = createRecords(ownerA, businessA, targetA, "A");
        recordsOfB = createRecords(ownerB, businessB, targetB, "B");
        rolesInA = Map.of("OWNER", ownerA, "ACCOUNTANT", accountant, "VIEWER", viewer);
    }

    @Test
    void everyBusinessEndpointIsListedAboveAndDeclaresItsPermission() {
        var actual = requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
                .filter(e -> e.getKey().getPatternValues().stream().anyMatch(p -> p.startsWith("/api/v1/organizations/")))
                .peek(e -> assertThat(e.getValue().getMethodAnnotation(RequiresPermission.class))
                        .as("@RequiresPermission on %s", e.getValue()).isNotNull())
                .flatMap(e -> e.getKey().getPatternValues().stream()
                        .flatMap(p -> e.getKey().getMethodsCondition().getMethods().stream().map(m -> m + " " + p)))
                .toList();

        assertThat(actual).containsExactlyInAnyOrderElementsOf(ENDPOINTS.stream().map(Endpoint::name).toList());
    }

    @Test
    void eachRoleCanDoExactlyWhatTheMatrixAllows() {
        for (var role : List.of("VIEWER", "ACCOUNTANT", "OWNER")) {
            // New records for each role, because the previous role changed the last ones.
            var records = createRecords(ownerA, businessA, recordsOfA.userId(), role);
            for (var endpoint : ENDPOINTS) {
                var expected = endpoint.roles().contains(role) ? endpoint.success() : 403;
                assertThat(call(rolesInA.get(role), endpoint, businessA, records))
                        .as("%s as %s", endpoint.name(), role).isEqualTo(expected);
            }
        }
    }

    @Test
    void outsidersCannotTellThatABusinessExists() {
        for (var endpoint : ENDPOINTS) {
            assertThat(call(ownerA, endpoint, businessB, recordsOfB)).as(endpoint.name()).isEqualTo(404);
            assertThat(call(ownerA, endpoint, UUID.randomUUID(), recordsOfB)).as(endpoint.name()).isEqualTo(404);
            assertThat(call(new Browser(port), endpoint, businessB, recordsOfB)).as(endpoint.name()).isEqualTo(401);
        }
        var real = ownerA.get("/api/v1/organizations/" + businessB).<String>json("$.detail");
        var invented = ownerA.get("/api/v1/organizations/" + UUID.randomUUID()).<String>json("$.detail");
        assertThat(real).isEqualTo(invented);
        assertThat(ownerA.get("/api/v1/organizations/not-an-id").status()).isEqualTo(404);
        assertThat(membersOf(ownerB, businessB)).containsOnlyKeys("ownerb@example.com", "targetb@example.com");
    }

    @Test
    void recordsOfAnotherBusinessAreNotFoundThroughYourOwn() {
        var withRecord = ENDPOINTS.stream().filter(e -> e.path().replace("{organizationId}", "").contains("{"))
                .toList();
        assertThat(withRecord).isNotEmpty();
        for (var endpoint : withRecord) {
            assertThat(call(ownerA, endpoint, businessA, recordsOfB)).as(endpoint.name()).isEqualTo(404);
        }
        assertThat(membersOf(ownerB, businessB)).containsEntry("targetb@example.com", "ACCOUNTANT");
        var contact = ownerB.get(contactsOf(businessB) + "/" + recordsOfB.contactId());
        assertThat(contact.<String>json("$.name")).isEqualTo("Contact B");
        assertThat(contact.<Integer>json("$.version")).isZero();
        assertThat(ownerB.get(taxRatesOf(businessB)).<List<Boolean>>json("$[*].retired")).containsExactly(false);
        assertThat(ownerB.get(invoicesOf(businessB) + "/" + recordsOfB.invoiceId()).<Integer>json("$.version")).isZero();
        assertThat(ownerB.get(invoicesOf(businessB)).<List<String>>json("$.invoices[*].status"))
                .containsExactly("DRAFT", "DRAFT", "ISSUED", "ISSUED", "ISSUED", "ISSUED");
        assertThat(ownerB.get(invoicesOf(businessB) + "/" + recordsOfB.creditableId() + "/credit-notes")
                .<List<Object>>json("$[*].voided")).containsOnlyNulls().hasSize(1);
        assertThat(ownerB.get(invoicesOf(businessB) + "/" + recordsOfB.overdueId() + "/tds-deductions")
                .<List<Object>>json("$[*].reversal")).containsOnlyNulls().hasSize(1);
        assertThat(ownerB.get(budgetsOf(businessB) + "?month=2099-01-01")
                .<List<Object>>json("$.categories[*].limit")).containsOnlyNulls();
        assertThat(ownerB.get(paymentsOf(businessB)).<List<Object>>json("$.payments[*].reversal"))
                .containsOnlyNulls();
        assertThat(ownerB.get(expensesOf(businessB)).<List<String>>json("$.expenses[*].status"))
                .containsExactly("PAID", "UNPAID", "PAID", "UNPAID", "UNPAID");
        assertThat(ownerB.get(expensesOf(businessB)).<List<Object>>json("$.expenses[*].recurring")).containsOnlyNulls();
        assertThat(ownerB.get(recurringOf(businessB)).<List<String>>json("$[*].description"))
                .containsExactly("Recurring B");
        assertThat(ownerB.get(expensesOf(businessB)).<List<Integer>>json("$.expenses[*].version")).containsOnly(0);
        assertThat(ownerB.get(categoriesOf(businessB)).<List<Boolean>>json("$[*].archived")).containsOnly(false);
        assertThat(ownerB.get(alertsOf(businessB)).<List<String>>json("$.alerts[*].id"))
                .containsExactly(recordsOfB.alertId());
        assertThat(ownerB.get(alertsOf(businessB) + "/limits").<Integer>json("$.version")).isZero();
    }

    @Test
    void listsNeverMixBusinesses() {
        assertThat(ownerA.get("/api/v1/organizations").<List<String>>json("$[*].legalName"))
                .containsExactly("Business A");
        assertThat(membersOf(ownerA, businessA)).doesNotContainKeys("ownerb@example.com", "targetb@example.com");
        assertThat(ownerA.get(contactsOf(businessA)).<List<String>>json("$.contacts[*].name"))
                .containsExactly("Contact A");
        assertThat(ownerA.get(taxRatesOf(businessA)).<List<String>>json("$[*].name")).containsExactly("Rate A");
        assertThat(ownerA.get(invoicesOf(businessA)).<List<String>>json("$.invoices[*].customerName"))
                .containsOnly("Contact A");
        assertThat(ownerA.get(invoicesOf(businessA) + "?status=ISSUED")
                .<List<String>>json("$.invoices[*].customerName")).containsOnly("Contact A");
        var tdsOfA = ownerA.get("/api/v1/organizations/" + businessA + "/tds-deductions?financialYear=2026");
        assertThat(tdsOfA.<String>json("$.total")).isEqualTo("0.01");
        assertThat(tdsOfA.body()).contains("Contact A").doesNotContain("Contact B");
        assertThat(ownerA.get(paymentsOf(businessA)).<List<String>>json("$.payments[*].customerName"))
                .containsExactly("Contact A");
        assertThat(ownerA.get(budgetsOf(businessA) + "?month=2026-12-01")
                .<List<String>>json("$.categories[*].categoryName")).contains("Category A").doesNotContain("Category B");
        assertThat(ownerA.get(categoriesOf(businessA)).<List<String>>json("$[*].name")).contains("Category A")
                .doesNotContain("Category B");
        for (var filter : List.of("", "?status=UNPAID", "?status=PAID")) {
            assertThat(ownerA.get(expensesOf(businessA) + filter).<List<String>>json("$.expenses[*].description"))
                    .containsOnly("Expense A");
        }
        assertThat(ownerA.get(recurringOf(businessA)).<List<String>>json("$[*].description"))
                .containsExactly("Recurring A");
        assertThat(ownerA.get(recurringOf(businessA) + "/" + recordsOfA.recurringExpenseId() + "/expenses")
                .<List<String>>json("$.suggested[*].description")).containsOnly("Expense A");
        var balance = "{\"balanceOn\": \"2026-12-01\", \"amount\": \"77\"}";
        assertThat(ownerB.post("/api/v1/organizations/" + businessB + "/cash-balances", balance).status())
                .isEqualTo(201);
        assertThat(ownerA.get("/api/v1/organizations/" + businessA + "/cash-balances")
                .<List<Object>>json("$.balances")).isEmpty();
        var forecast = ownerA.get("/api/v1/organizations/" + businessA + "/forecast");
        assertThat(forecast.<Object>json("$.cash")).isNull();
        assertThat(forecast.<List<String>>json("$.expectedInvoices[*].customerName")).containsOnly("Contact A");
        assertThat(forecast.<List<String>>json("$.overdueInvoices[*].customerName")).containsOnly("Contact A");
        assertThat(forecast.body()).doesNotContain("Recurring B").doesNotContain("Category B");
        var reports = "/api/v1/organizations/" + businessA + "/reports";
        assertThat(ownerA.get(reports + "/receivables-aging").<List<String>>json("$.customers[*].customerName"))
                .containsExactly("Contact A");
        assertThat(ownerA.get(reports + "/spending" + PERIOD).<List<String>>json("$.categories[*].categoryName"))
                .containsExactly("Category A");
        assertThat(ownerA.get(alertsOf(businessA)).<List<String>>json("$.alerts[*].message")).singleElement()
                .asString().contains("Contact A");
        // Another business's customer or invoice in a filter finds nothing.
        assertThat(ownerA.get(invoicesOf(businessA) + "?customerId=" + recordsOfB.contactId())
                .<List<Object>>json("$.invoices")).isEmpty();
        assertThat(ownerA.get(paymentsOf(businessA) + "?invoiceId=" + recordsOfB.payableId())
                .<List<Object>>json("$.payments")).isEmpty();
        assertThat(ownerA.get(contactsOf(businessA) + "?search=contact").body()).doesNotContain("Contact B");
        assertThat(ownerA.get("/api/v1/organizations/" + businessA + "/audit-events").body())
                .doesNotContain("Business B").doesNotContain("Contact B")
                .doesNotContain("targetb@example.com").doesNotContain("OwnerB");
    }

    @Test
    void aRemovedMemberLosesAccessAtOnceAndAChangedRoleAppliesAtOnce() {
        var accountant = rolesInA.get("ACCOUNTANT");
        var members = "/api/v1/organizations/" + businessA + "/members/";
        assertThat(ownerA.put(members + userId(accountant), "{\"role\": \"OWNER\"}").status()).isEqualTo(200);
        assertThat(accountant.get("/api/v1/organizations/" + businessA + "/audit-events").status()).isEqualTo(200);

        assertThat(ownerA.delete(members + userId(accountant)).status()).isEqualTo(204);

        for (var endpoint : ENDPOINTS) {
            assertThat(call(accountant, endpoint, businessA, recordsOfA)).as(endpoint.name()).isEqualTo(404);
        }
        assertThat(accountant.get("/api/v1/organizations").<List<String>>json("$[*].id")).isEmpty();
        assertThat(accountant.get("/api/v1/auth/me").status()).isEqualTo(200);
    }

    @Test
    void changesNeedACsrfToken() {
        for (var endpoint : ENDPOINTS.stream().filter(e -> !e.method().equals("GET")).toList()) {
            var response = ownerA.send(endpoint.method(), url(endpoint, businessA, recordsOfA), endpoint.body(), null);
            assertThat(response.status()).as(endpoint.name()).isEqualTo(403);
            assertThat(response.<String>json("$.code")).isEqualTo("CSRF_TOKEN_INVALID");
        }
    }

    private int call(Browser browser, Endpoint endpoint, UUID organizationId, Records records) {
        if (endpoint.method().equals("POST") && endpoint.path().contains("/import")) {
            return browser.upload(url(endpoint, organizationId, records),
                    records.fillIn(endpoint.body()).getBytes(StandardCharsets.UTF_8), UUID.randomUUID().toString(),
                    "rows", "1").status();
        }
        return browser.send(endpoint.method(), url(endpoint, organizationId, records), records.fillIn(endpoint.body()))
                .status();
    }

    private static String url(Endpoint endpoint, UUID organizationId, Records records) {
        return records.fillIn(endpoint.path()).replace("{organizationId}", organizationId.toString())
                + (endpoint.method().equals("PUT") && !endpoint.path().contains("{userId}") ? "?version=0" : "");
    }

    private static Map<String, String> membersOf(Browser browser, UUID organizationId) {
        List<Map<String, String>> members = browser.get("/api/v1/organizations/" + organizationId + "/members").json("$");
        return members.stream().collect(Collectors.toMap(m -> m.get("email"), m -> m.get("role")));
    }
}
