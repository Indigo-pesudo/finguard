package com.finguard.contacts;

import static com.finguard.contacts.ContactApi.contact;
import static com.finguard.contacts.ContactApi.contactsOf;
import static com.finguard.contacts.ContactApi.createContact;
import static com.finguard.contacts.ContactApi.customer;
import static com.finguard.organization.BusinessApi.VALID_GSTIN;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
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
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ContactIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private UUID shop;
    private String contacts;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = createBusiness(asha, "Asha Traders");
        contacts = contactsOf(shop);
    }

    // Details

    @Test
    void savesAContactWithTidiedText() {
        var id = createContact(asha, shop, """
                {"name": "  Ravi Stores ", "customer": true, "vendor": true, "stateCode": "27",
                 "gstin": " 27aapfu0939f1zv ", "address": "   "}""");

        var saved = asha.get(contacts + "/" + id);
        assertThat(saved.<Map<String, Object>>json("$"))
                .containsEntry("name", "Ravi Stores").containsEntry("customer", true).containsEntry("vendor", true)
                .containsEntry("gstin", VALID_GSTIN).containsEntry("address", null)
                .containsEntry("archived", false).containsEntry("version", 0);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "' ',  true,  false, 27, null,            name",
            "Ravi, false, false, 27, null,            customer",
            "Ravi, true,  false, 99, null,            stateCode",
            "Ravi, true,  false, '', null,            stateCode",
            "Ravi, true,  false, 27, 27AAPFU0939F1ZX, gstin",
            "Ravi, true,  false, 29, 27AAPFU0939F1ZV, gstin"})
    void rejectsWrongDetailsBesideTheField(String name, boolean customer, boolean vendor, String state, String gstin,
            String field) {
        var body = contact(name, customer, vendor, state, gstin);
        var id = createContact(asha, shop, customer("Existing"));

        for (var response : List.of(asha.post(contacts, body), asha.put(contacts + "/" + id + "?version=0", body))) {
            assertThat(response.status()).isEqualTo(400);
            assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
        }
        assertThat(names("")).containsExactly("Existing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=-1", "?type=FRIEND", "?archived=maybe"})
    void rejectsWrongFilters(String query) {
        assertThat(asha.get(contacts + query).status()).isEqualTo(400);
    }

    @Test
    void rejectsCharactersTheDatabaseCannotStore() {
        var response = asha.post(contacts, customer("Ra\\u0000vi"));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.<String>json("$.code")).isEqualTo("INVALID_CHARACTER");
        assertThat(asha.get(contacts + "?search=%00").status()).isEqualTo(400);
    }

    @Test
    void anUnknownContactIsNotFound() {
        assertThat(asha.get(contacts + "/" + UUID.randomUUID()).status()).isEqualTo(404);
        assertThat(asha.get(contacts + "/not-an-id").status()).isEqualTo(400);
    }

    // Lost edits

    @Test
    void anEditBasedOnAnOldVersionIsRefused() {
        var id = createContact(asha, shop, customer("Ravi"));
        var first = asha.put(contacts + "/" + id + "?version=0", customer("Ravi Stores"));
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.<Integer>json("$.version")).isEqualTo(1);

        var second = asha.put(contacts + "/" + id + "?version=0", customer("Lost"));

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.<String>json("$.code")).isEqualTo("CHANGED_BY_SOMEONE_ELSE");
        assertThat(names("")).containsExactly("Ravi Stores");
    }

    @Test
    void onlyOneOfTwoSimultaneousEditsWins() throws Exception {
        var id = createContact(asha, shop, customer("Ravi"));
        asha.get(contacts);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var edits = IntStream.range(0, 8).<Callable<Integer>>mapToObj(i -> () ->
                    asha.put(contacts + "/" + id + "?version=0", customer("Edit " + i)).status()).toList();
            var results = pool.invokeAll(edits).stream().map(f -> f.resultNow()).sorted().toList();
            assertThat(results).containsExactly(200, 409, 409, 409, 409, 409, 409, 409);
        }
        assertThat(actions()).containsExactly("CONTACT_UPDATED", "CONTACT_CREATED", "ORGANIZATION_CREATED");
    }

    // Finding

    @Test
    void searchMatchesAnyPartOfTheNameAndTreatsSymbolsAsText() {
        for (var name : List.of("banana Mart", "Apple 100% Juice", "Under_score", "Wow! Shop", "Cherry")) {
            createContact(asha, shop, customer(name));
        }
        assertThat(names("")).containsExactly("Apple 100% Juice", "banana Mart", "Cherry", "Under_score", "Wow! Shop");
        assertThat(names("?search=" + encode(" MART "))).containsExactly("banana Mart");
        assertThat(names("?search=" + encode("%"))).containsExactly("Apple 100% Juice");
        assertThat(names("?search=_")).containsExactly("Under_score");
        assertThat(names("?search=!")).containsExactly("Wow! Shop");
        assertThat(names("?search=" + encode("' OR 1=1 --"))).isEmpty();
    }

    @Test
    void filtersByType() {
        createContact(asha, shop, contact("Buyer", true, false, "27", null));
        createContact(asha, shop, contact("Seller", false, true, "27", null));
        createContact(asha, shop, contact("Both", true, true, "27", null));

        assertThat(names("?type=CUSTOMER")).containsExactly("Both", "Buyer");
        assertThat(names("?type=VENDOR")).containsExactly("Both", "Seller");
        assertThat(names("?type=VENDOR&search=sell")).containsExactly("Seller");
    }

    @Test
    void longListsComeInPagesWithoutGapsOrRepeats() {
        // Equal names check that the order is still fixed.
        jdbc.update("""
                INSERT INTO contacts (id, organization_id, name, customer, vendor, state_code, version, created_at)
                SELECT gen_random_uuid(), ?, 'Same name', TRUE, FALSE, '27', 0, now() FROM generate_series(1, 101)""",
                shop);
        var pages = List.of(asha.get(contacts), asha.get(contacts + "?page=1"), asha.get(contacts + "?page=2"));

        assertThat(pages).extracting(p -> p.<List<String>>json("$.contacts[*].id").size()).containsExactly(50, 50, 1);
        assertThat(pages).extracting(p -> p.<Boolean>json("$.hasMore")).containsExactly(true, true, false);
        assertThat(pages.stream().flatMap(p -> p.<List<String>>json("$.contacts[*].id").stream()))
                .doesNotHaveDuplicates().hasSize(101);
    }

    // Archiving

    @Test
    void anArchivedContactLeavesTheListAndCannotBeEditedUntilRestored() {
        var id = createContact(asha, shop, customer("Ravi"));
        var one = contacts + "/" + id;

        assertThat(asha.post(one + "/archive", "").<Boolean>json("$.archived")).isTrue();
        assertThat(asha.post(one + "/archive", "").status()).isEqualTo(200);

        assertThat(names("")).isEmpty();
        assertThat(names("?archived=true")).containsExactly("Ravi");
        assertThat(asha.get(one).status()).isEqualTo(200);
        var edit = asha.put(one + "?version=1", customer("New"));
        assertThat(edit.status()).isEqualTo(422);
        assertThat(edit.<String>json("$.code")).isEqualTo("CONTACT_ARCHIVED");

        assertThat(asha.post(one + "/restore", "").<Boolean>json("$.archived")).isFalse();
        assertThat(names("")).containsExactly("Ravi");
        assertThat(actions()).containsExactly(
                "CONTACT_RESTORED", "CONTACT_ARCHIVED", "CONTACT_CREATED", "ORGANIZATION_CREATED");
    }

    // Audit log

    @Test
    void recordsWhatChangedAndAlwaysNamesTheContact() {
        var id = createContact(asha, shop, customer("Ravi"));
        asha.put(contacts + "/" + id + "?version=0", customer("Ravi"));
        assertThat(actions()).containsExactly("CONTACT_CREATED", "ORGANIZATION_CREATED");

        asha.put(contacts + "/" + id + "?version=0", contact("Ravi", true, true, "27", null));

        assertThat(events().<Map<String, Map<String, Object>>>json("$.events[0].changes")).isEqualTo(Map.of(
                "name", Map.of("before", "Ravi", "after", "Ravi"),
                "vendor", Map.of("before", false, "after", true)));
    }

    // Database rules

    @Test
    void theDatabaseAlsoRefusesWrongContacts() {
        var insert = """
                INSERT INTO contacts (id, organization_id, name, customer, vendor, state_code, gstin, version, created_at)
                VALUES (gen_random_uuid(), ?, 'Ravi', ?, FALSE, ?, ?, 0, now())""";
        assertThatThrownBy(() -> jdbc.update(insert, shop, false, "27", null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("customer_or_vendor");
        assertThatThrownBy(() -> jdbc.update(insert, shop, true, "29", VALID_GSTIN))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("gstin_matches_state");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM contacts"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission denied");
    }

    private List<String> names(String query) {
        return asha.get(contacts + query).json("$.contacts[*].name");
    }

    private Browser.Response events() {
        return asha.get("/api/v1/organizations/" + shop + "/audit-events");
    }

    private List<String> actions() {
        return events().json("$.events[*].action");
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
