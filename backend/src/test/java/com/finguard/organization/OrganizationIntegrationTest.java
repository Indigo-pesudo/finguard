package com.finguard.organization;

import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.VALID_GSTIN;
import static com.finguard.organization.BusinessApi.addMember;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.details;
import static com.finguard.organization.BusinessApi.member;
import static com.finguard.organization.BusinessApi.register;
import static com.finguard.organization.BusinessApi.userId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import com.finguard.audit.AuditLog;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrganizationIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AuditLog audit;

    private Browser asha;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
    }

    // Business details

    @Test
    void theCreatorBecomesOwnerAndTextIsTidied() {
        var response = asha.post(ORGANIZATIONS, details("  Asha Traders ", "27", "REGULAR", " 27aapfu0939f1zv ", "at"));

        assertThat(response.status()).isEqualTo(201);
        assertThat(response.<String>json("$.legalName")).isEqualTo("Asha Traders");
        assertThat(response.<String>json("$.gstin")).isEqualTo(VALID_GSTIN);
        assertThat(response.<String>json("$.invoicePrefix")).isEqualTo("AT");
        assertThat(response.<String>json("$.role")).isEqualTo("OWNER");
        assertThat(asha.get(ORGANIZATIONS).<List<String>>json("$[*].role")).containsExactly("OWNER");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "' ', 27, UNREGISTERED, null, INV, legalName",
        "Shop, 99, UNREGISTERED, null, INV, stateCode",
        "Shop, 28, UNREGISTERED, null, INV, stateCode",
        "Shop, 27, UNREGISTERED, 27AAPFU0939F1ZV, INV, gstin",
        "Shop, 27, REGULAR, null, INV, gstin",
        "Shop, 27, COMPOSITION, '', INV, gstin",
        "Shop, 27, REGULAR, 27AAPFU0939F1ZW, INV, gstin",
        "Shop, 29, REGULAR, 27AAPFU0939F1ZV, INV, gstin",
        "Shop, 27, UNREGISTERED, null, ABCDE, invoicePrefix",
        "Shop, 27, UNREGISTERED, null, A/B, invoicePrefix",
        "Shop, 27, UNREGISTERED, null, '', invoicePrefix",
    })
    void invalidDetailsNameTheFieldAndSaveNothing(String name, String state, String gstStatus, String gstin,
            String prefix, String field) {
        var response = asha.post(ORGANIZATIONS, details(name, state, gstStatus, gstin, prefix));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
        assertThat(count("organizations") + count("memberships") + count("audit_events")).isZero();
    }

    @Test
    void theDatabaseAlsoRejectsAGstinFromAnotherState() {
        var business = createBusiness(asha, "Shop");
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE organizations SET gst_status = 'REGULAR', gstin = '29AAPFU0939F1ZV' WHERE id = ?", business))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_organizations_gstin_matches_state");
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE organizations SET gst_status = 'REGULAR' WHERE id = ?", business))
                .hasMessageContaining("ck_organizations_gstin_matches_status");
    }

    @Test
    void anEditBasedOnOldDetailsIsRejected() {
        var url = ORGANIZATIONS + "/" + createBusiness(asha, "Shop");
        assertThat(asha.put(url + "?version=0", details("First edit")).<Integer>json("$.version")).isEqualTo(1);

        var second = asha.put(url + "?version=0", details("Second edit"));

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.<String>json("$.code")).isEqualTo("CHANGED_BY_SOMEONE_ELSE");
        assertThat(asha.get(url).<String>json("$.legalName")).isEqualTo("First edit");
    }

    @Test
    void simultaneousEditsNeverOverwriteEachOther() throws Exception {
        var url = ORGANIZATIONS + "/" + createBusiness(asha, "Shop") + "?version=0";
        var statuses = together(
                () -> asha.send("PUT", url, details("One"), asha.cookies.get("XSRF-TOKEN")).status(),
                () -> asha.send("PUT", url, details("Two"), asha.cookies.get("XSRF-TOKEN")).status());

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }

    // Members

    @Test
    void anOwnerAddsARegisteredUserByEmail() {
        register(port, "Ravi");
        var business = createBusiness(asha, "Shop");
        var url = ORGANIZATIONS + "/" + business + "/members";

        assertThat(asha.post(url, "{\"email\": \" RAVI@example.com\", \"role\": \"VIEWER\"}").status()).isEqualTo(201);
        assertThat(asha.post(url, member("Ravi", "OWNER")).<String>json("$.code")).isEqualTo("ALREADY_A_MEMBER");
        var unknown = asha.post(url, member("Nobody", "VIEWER"));
        assertThat(unknown.status()).isEqualTo(400);
        assertThat(unknown.<Map<String, String>>json("$.errors")).containsOnlyKeys("email");
        assertThat(asha.post(url, member("Ravi", "ADMIN")).status()).isEqualTo(400);
        assertThat(asha.get(url).<List<String>>json("$[*].displayName")).containsExactly("Asha", "Ravi");
    }

    @Test
    void theLastOwnerCannotLeaveOrStepDown() {
        register(port, "Ravi");
        var business = createBusiness(asha, "Shop");
        addMember(asha, business, "Ravi", "ACCOUNTANT");
        var self = ORGANIZATIONS + "/" + business + "/members/" + userId(asha);

        for (var response : List.of(asha.put(self, "{\"role\": \"VIEWER\"}"), asha.delete(self))) {
            assertThat(response.status()).isEqualTo(422);
            assertThat(response.<String>json("$.code")).isEqualTo("LAST_OWNER");
        }
        assertThat(asha.put(self, "{\"role\": \"OWNER\"}").status()).isEqualTo(200);
        assertThat(actions(business)).containsExactly("MEMBER_ADDED", "ORGANIZATION_CREATED");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void twoOwnersRemovingEachOtherLeaveOneOwner(int attempt) throws Exception {
        var ravi = register(port, "Ravi");
        var business = createBusiness(asha, "Shop");
        addMember(asha, business, "Ravi", "OWNER");
        var members = ORGANIZATIONS + "/" + business + "/members/";
        String ashaId = userId(asha);
        String raviId = userId(ravi);

        var statuses = together(() -> asha.delete(members + raviId).status(), () -> ravi.delete(members + ashaId).status());

        assertThat(statuses).containsExactlyInAnyOrder(204, 404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM memberships WHERE organization_id = ? AND role = 'OWNER'",
                Integer.class, business)).isEqualTo(1);
    }

    // Audit log

    @Test
    void everyChangeIsRecordedWithWhoAndBeforeAndAfter() {
        var raviId = userId(register(port, "Ravi"));
        var business = createBusiness(asha, "Shop");
        var url = ORGANIZATIONS + "/" + business;
        asha.put(url + "?version=0", details("New Shop"));
        asha.put(url + "?version=1", details("New Shop")); // no change, so no event
        addMember(asha, business, "Ravi", "VIEWER");
        asha.put(url + "/members/" + raviId, "{\"role\": \"ACCOUNTANT\"}");
        asha.delete(url + "/members/" + raviId);

        var log = asha.get(url + "/audit-events");
        assertThat(log.<List<String>>json("$.events[*].action")).containsExactly("MEMBER_REMOVED",
                "MEMBER_ROLE_CHANGED", "MEMBER_ADDED", "ORGANIZATION_UPDATED", "ORGANIZATION_CREATED");
        assertThat(log.<List<String>>json("$.events[*].actorName")).containsOnly("Asha");
        assertThat(log.<Map<String, Object>>json("$.events[3].changes"))
                .isEqualTo(Map.of("legalName", Map.of("before", "Shop", "after", "New Shop")));
        assertThat(log.<Map<String, Object>>json("$.events[1].changes.role"))
                .isEqualTo(Map.of("before", "VIEWER", "after", "ACCOUNTANT"));
        assertThat(log.<String>json("$.events[0].recordId")).isEqualTo(raviId);
        assertThat(log.<Boolean>json("$.hasMore")).isFalse();
    }

    @Test
    void theApplicationCannotRewriteHistory() {
        createBusiness(asha, "Shop");
        for (var sql : List.of("UPDATE audit_events SET actor_name = 'x'", "DELETE FROM audit_events",
                "TRUNCATE audit_events")) {
            assertThatThrownBy(() -> jdbc.execute(sql)).rootCause()
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
        }
    }

    @Test
    void ifTheAuditEventCannotBeSavedNothingIs() throws SQLException {
        register(port, "Ravi");
        var business = createBusiness(asha, "Shop");
        var url = ORGANIZATIONS + "/" + business;
        TestDatabase.execute(postgres, "REVOKE INSERT ON audit_events FROM finguard_app");
        try {
            assertThat(asha.post(ORGANIZATIONS, details("Other")).status()).isEqualTo(500);
            assertThat(asha.put(url + "?version=0", details("Renamed")).status()).isEqualTo(500);
            var failed = asha.post(url + "/members", member("Ravi", "OWNER"));
            assertThat(failed.status()).isEqualTo(500);
            assertThat(failed.body()).contains("INTERNAL_ERROR").doesNotContain("audit_events");
        } finally {
            TestDatabase.execute(postgres, "GRANT INSERT ON audit_events TO finguard_app");
        }
        assertThat(asha.get(ORGANIZATIONS).<List<String>>json("$[*].legalName")).containsExactly("Shop");
        assertThat(count("memberships")).isEqualTo(1);
        assertThat(actions(business)).containsExactly("ORGANIZATION_CREATED");
    }

    @Test
    void recordingOutsideATransactionIsRefused() {
        assertThatThrownBy(() -> audit.record(UUID.randomUUID(), UUID.randomUUID(), "A", "B", UUID.randomUUID(), Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void longHistoriesComeInPagesOfFifty() {
        var business = createBusiness(asha, "Shop");
        jdbc.update("""
                INSERT INTO audit_events SELECT gen_random_uuid(), organization_id, occurred_at - n * interval '1 second',
                    actor_id, actor_name, 'OLD', record_type, record_id, '{}'
                FROM audit_events, generate_series(1, 50) n""");
        var url = ORGANIZATIONS + "/" + business + "/audit-events";

        var first = asha.get(url);
        assertThat(first.<List<String>>json("$.events[*].id")).hasSize(50);
        assertThat(first.<Boolean>json("$.hasMore")).isTrue();
        var second = asha.get(url + "?page=1");
        assertThat(second.<List<String>>json("$.events[*].id")).hasSize(1)
                .doesNotContainAnyElementsOf(first.<List<String>>json("$.events[*].id"));
        assertThat(second.<Boolean>json("$.hasMore")).isFalse();
        assertThat(asha.get(url + "?page=-1").status()).isEqualTo(400);
    }

    @Test
    void statesAreListedForForms() {
        assertThat(asha.get("/api/v1/states").<List<String>>json("$[?(@.code == '27')].name"))
                .containsExactly("Maharashtra");
    }

    private List<String> actions(UUID business) {
        return asha.get(ORGANIZATIONS + "/" + business + "/audit-events").json("$.events[*].action");
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static List<Integer> together(Callable<Integer> one, Callable<Integer> two) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(one);
            var second = pool.submit(two);
            return List.of(first.get(), second.get());
        }
    }
}
