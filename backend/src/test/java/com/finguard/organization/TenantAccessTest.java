package com.finguard.organization;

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

    /** {@code success} is the answer for allowed roles. {userId} is a member of the business. */
    private record Endpoint(String method, String path, String roles, int success, String body) {

        String name() {
            return method + " " + path;
        }
    }

    private static final List<Endpoint> ENDPOINTS = List.of(
            new Endpoint("GET", BASE, EVERYONE, 200, ""),
            new Endpoint("PUT", BASE, "OWNER", 200, details("Renamed")),
            new Endpoint("GET", BASE + "/members", EVERYONE, 200, ""),
            new Endpoint("POST", BASE + "/members", "OWNER", 201, member("Newcomer", "VIEWER")),
            new Endpoint("PUT", BASE + "/members/{userId}", "OWNER", 200, "{\"role\": \"VIEWER\"}"),
            new Endpoint("DELETE", BASE + "/members/{userId}", "OWNER", 204, ""),
            new Endpoint("GET", BASE + "/audit-events", "OWNER", 200, ""));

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
    private String targetInA;
    private String targetInB;

    @BeforeEach
    void twoBusinesses() throws SQLException {
        TestDatabase.clear(postgres);
        ownerA = register(port, "OwnerA");
        ownerB = register(port, "OwnerB");
        var accountant = register(port, "Accountant");
        var viewer = register(port, "Viewer");
        targetInA = userId(register(port, "TargetA"));
        targetInB = userId(register(port, "TargetB"));
        register(port, "Newcomer");

        businessA = createBusiness(ownerA, "Business A");
        businessB = createBusiness(ownerB, "Business B");
        addMember(ownerA, businessA, "Accountant", "ACCOUNTANT");
        addMember(ownerA, businessA, "Viewer", "VIEWER");
        addMember(ownerA, businessA, "TargetA", "ACCOUNTANT");
        addMember(ownerB, businessB, "TargetB", "ACCOUNTANT");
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
            for (var endpoint : ENDPOINTS) {
                var expected = endpoint.roles().contains(role) ? endpoint.success() : 403;
                assertThat(call(rolesInA.get(role), endpoint, businessA, targetInA))
                        .as("%s as %s", endpoint.name(), role).isEqualTo(expected);
            }
        }
    }

    @Test
    void outsidersCannotTellThatABusinessExists() {
        for (var endpoint : ENDPOINTS) {
            assertThat(call(ownerA, endpoint, businessB, targetInB)).as(endpoint.name()).isEqualTo(404);
            assertThat(call(ownerA, endpoint, UUID.randomUUID(), targetInB)).as(endpoint.name()).isEqualTo(404);
            assertThat(call(new Browser(port), endpoint, businessB, targetInB)).as(endpoint.name()).isEqualTo(401);
        }
        var real = ownerA.get("/api/v1/organizations/" + businessB).<String>json("$.detail");
        var invented = ownerA.get("/api/v1/organizations/" + UUID.randomUUID()).<String>json("$.detail");
        assertThat(real).isEqualTo(invented);
        assertThat(ownerA.get("/api/v1/organizations/not-an-id").status()).isEqualTo(404);
        assertThat(membersOf(ownerB, businessB)).containsOnlyKeys("ownerb@example.com", "targetb@example.com");
    }

    @Test
    void recordsOfAnotherBusinessAreNotFoundThroughYourOwn() {
        var withRecord = ENDPOINTS.stream().filter(e -> e.path().contains("{userId}")).toList();
        assertThat(withRecord).isNotEmpty();
        for (var endpoint : withRecord) {
            assertThat(call(ownerA, endpoint, businessA, targetInB)).as(endpoint.name()).isEqualTo(404);
        }
        assertThat(membersOf(ownerB, businessB)).containsEntry("targetb@example.com", "ACCOUNTANT");
    }

    @Test
    void listsNeverMixBusinesses() {
        assertThat(ownerA.get("/api/v1/organizations").<List<String>>json("$[*].legalName"))
                .containsExactly("Business A");
        assertThat(membersOf(ownerA, businessA)).doesNotContainKeys("ownerb@example.com", "targetb@example.com");
        assertThat(ownerA.get("/api/v1/organizations/" + businessA + "/audit-events").body())
                .doesNotContain("Business B").doesNotContain("targetb@example.com").doesNotContain("OwnerB");
    }

    @Test
    void aRemovedMemberLosesAccessAtOnceAndAChangedRoleAppliesAtOnce() {
        var accountant = rolesInA.get("ACCOUNTANT");
        var members = "/api/v1/organizations/" + businessA + "/members/";
        assertThat(ownerA.put(members + userId(accountant), "{\"role\": \"OWNER\"}").status()).isEqualTo(200);
        assertThat(accountant.get("/api/v1/organizations/" + businessA + "/audit-events").status()).isEqualTo(200);

        assertThat(ownerA.delete(members + userId(accountant)).status()).isEqualTo(204);

        for (var endpoint : ENDPOINTS) {
            assertThat(call(accountant, endpoint, businessA, targetInA)).as(endpoint.name()).isEqualTo(404);
        }
        assertThat(accountant.get("/api/v1/organizations").<List<String>>json("$[*].id")).isEmpty();
        assertThat(accountant.get("/api/v1/auth/me").status()).isEqualTo(200);
    }

    @Test
    void changesNeedACsrfToken() {
        for (var endpoint : ENDPOINTS.stream().filter(e -> !e.method().equals("GET")).toList()) {
            var response = ownerA.send(endpoint.method(), url(endpoint, businessA, targetInA), endpoint.body(), null);
            assertThat(response.status()).as(endpoint.name()).isEqualTo(403);
            assertThat(response.<String>json("$.code")).isEqualTo("CSRF_TOKEN_INVALID");
        }
    }

    private int call(Browser browser, Endpoint endpoint, UUID organizationId, String userId) {
        return browser.send(endpoint.method(), url(endpoint, organizationId, userId), endpoint.body()).status();
    }

    private static String url(Endpoint endpoint, UUID organizationId, String userId) {
        return endpoint.path().replace("{organizationId}", organizationId.toString()).replace("{userId}", userId)
                + (endpoint.method().equals("PUT") && !endpoint.path().contains("{userId}") ? "?version=0" : "");
    }

    private static Map<String, String> membersOf(Browser browser, UUID organizationId) {
        List<Map<String, String>> members = browser.get("/api/v1/organizations/" + organizationId + "/members").json("$");
        return members.stream().collect(Collectors.toMap(m -> m.get("email"), m -> m.get("role")));
    }
}
