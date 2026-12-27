package com.finguard.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Sends real HTTP requests, so cookies, CSRF checks and stored sessions behave as in a browser. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTest {

    private static final String ME = "/api/v1/auth/me";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String PASSWORD = "correct horse battery";

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    @Autowired
    PostgreSQLContainer postgres;

    @BeforeEach
    void clearDatabase() throws SQLException {
        TestDatabase.clear(postgres);
    }

    // Registration

    @Test
    void registeringCreatesTheUserAndLogsThemIn() {
        var browser = browser();
        var response = browser.post(REGISTER, registration("  Asha@Example.com ", " Asha Rao ", PASSWORD));

        assertThat(response.status()).isEqualTo(201);
        assertThat(response.<String>json("$.email")).isEqualTo("asha@example.com");
        assertThat(response.<String>json("$.displayName")).isEqualTo("Asha Rao");
        assertThat(response.body()).doesNotContainIgnoringCase("password").doesNotContain("bcrypt");
        assertThat(browser.get(ME).<String>json("$.email")).isEqualTo("asha@example.com");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users", String.class))
                .startsWith("{bcrypt}$2a$12$").doesNotContain(PASSWORD);
    }

    @Test
    void anEmailCanRegisterOnlyOnceWhateverItsLetterCase() {
        register("asha@example.com");
        var response = browser().post(REGISTER, registration("ASHA@example.com", "Other", PASSWORD));

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.<String>json("$.code")).isEqualTo("EMAIL_TAKEN");
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void simultaneousRegistrationsCreateOneUser() throws Exception {
        var statuses = inParallel(6, () ->
                browser().post(REGISTER, registration("asha@example.com", "Asha", PASSWORD)).status());

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses.stream().filter(s -> s == 201)).hasSize(1);
        assertThat(count("users")).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
        "not-an-email, Asha, correct horse battery, email",
        "'', Asha, correct horse battery, email",
        "aşha@example.com, Asha, correct horse battery, email",
        "asha@example.com, '   ', correct horse battery, displayName",
        "asha@example.com, Asha, elevenchars, password",
        "asha@example.com, Asha, '              ', password",
        // 25 characters, but 75 bytes, which is more than bcrypt reads.
        "asha@example.com, Asha, ₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹₹, password",
    })
    void invalidRegistrationsNameTheFieldAndNeverRepeatThePassword(String email, String name, String password,
            String field) {
        var response = browser().post(REGISTER, registration(email, name, password));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.<String>json("$.code")).isEqualTo("VALIDATION_FAILED");
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
        assertThat(response.body()).doesNotContain(password.isBlank() ? "\u0000" : password);
        assertThat(count("users")).isZero();
    }

    @Test
    void unreadableJsonIsABadRequest() {
        var response = browser().post(REGISTER, "{");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.<String>json("$.code")).isEqualTo("BAD_REQUEST");
    }

    @Test
    void theDatabaseItselfRejectsMixedCaseEmails() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO users (id, email, display_name, password_hash, created_at)
                VALUES (?, 'Asha@example.com', 'Asha', 'x', now())""", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // Login and sessions

    @Test
    void loggingInStartsASessionStoredInTheDatabase() {
        register("asha@example.com");
        jdbc.update("DELETE FROM spring_session");

        var browser = browser();
        assertThat(browser.get(ME).status()).isEqualTo(401);
        assertThat(browser.post(LOGIN, credentials(" ASHA@example.com", PASSWORD)).status()).isEqualTo(200);
        assertThat(browser.get(ME).status()).isEqualTo(200);
        assertThat(count("spring_session")).isEqualTo(1);
    }

    @Test
    void sessionCookieIsHiddenFromJavaScriptAndLimitedToOurSite() {
        var response = browser().post(REGISTER, registration("asha@example.com", "Asha", PASSWORD));

        assertThat(response.setCookie("SESSION")).contains("HttpOnly").contains("SameSite=Lax");
        assertThat(response.raw().headers().firstValue("Cache-Control")).hasValueSatisfying(
                value -> assertThat(value).contains("no-store"));
    }

    @Test
    void cookiesAreMarkedSecureOverHttps() throws Exception {
        // Not Spring's csrf() helper: it replaces the token storage for every later test as well.
        var token = mvc.perform(get(ME).secure(true)).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var cookies = mvc.perform(post(REGISTER).secure(true)
                        .cookie(token)
                        .header("X-XSRF-TOKEN", token.getValue())
                        .contentType("application/json")
                        .content(registration("asha@example.com", "Asha", PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeaders("Set-Cookie");

        assertThat(token.getSecure()).isTrue();
        assertThat(cookies).filteredOn(cookie -> cookie.startsWith("SESSION="))
                .singleElement().asString().contains("Secure");
    }

    @Test
    void wrongPasswordAndUnknownEmailLookIdentical() {
        register("asha@example.com");
        var wrongPassword = browser().post(LOGIN, credentials("asha@example.com", "wrong password"));
        var unknownEmail = browser().post(LOGIN, credentials("nobody@example.com", "wrong password"));

        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(wrongPassword.<String>json("$.code")).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknownEmail.status()).isEqualTo(401);
        assertThat(unknownEmail.body()).isEqualTo(wrongPassword.body());
        assertThat(wrongPassword.setCookie("SESSION")).isNull();
    }

    @Test
    void loginReplacesAnyEarlierSession() {
        var browser = browser();
        browser.post(REGISTER, registration("asha@example.com", "Asha", PASSWORD));
        var before = browser.cookies.get("SESSION");

        browser.post(LOGIN, credentials("asha@example.com", PASSWORD));

        assertThat(browser.cookies.get("SESSION")).isNotEqualTo(before);
        assertThat(withSession(before).get(ME).status()).isEqualTo(401);
    }

    @Test
    void aSessionIdChosenByAnAttackerIsNotAccepted() {
        register("asha@example.com");
        var planted = Base64.getEncoder().encodeToString(UUID.randomUUID().toString().getBytes());
        var browser = withSession(planted);

        assertThat(browser.post(LOGIN, credentials("asha@example.com", PASSWORD)).status()).isEqualTo(200);
        assertThat(browser.cookies.get("SESSION")).isNotEqualTo(planted);
        assertThat(withSession(planted).get(ME).status()).isEqualTo(401);
    }

    @Test
    void anIdleSessionExpires() {
        var browser = register("asha@example.com");
        assertThat(jdbc.queryForObject("SELECT max_inactive_interval FROM spring_session", Integer.class))
                .isEqualTo(30 * 60);

        jdbc.update("UPDATE spring_session SET last_access_time = last_access_time - 1801000, "
                + "expiry_time = expiry_time - 1801000");

        assertThat(browser.get(ME).status()).isEqualTo(401);
    }

    @Test
    void aSessionWhoseUserIsGoneIsNotLoggedIn() {
        var browser = register("asha@example.com");
        jdbc.update("DELETE FROM users");

        assertThat(browser.get(ME).status()).isEqualTo(401);
    }

    // Logout

    @Test
    void loggingOutEndsTheSessionOnTheServer() {
        var browser = register("asha@example.com");
        var session = browser.cookies.get("SESSION");

        assertThat(browser.post(LOGOUT, "").status()).isEqualTo(204);

        assertThat(browser.cookies).doesNotContainKey("SESSION");
        assertThat(withSession(session).get(ME).status()).isEqualTo(401);
        assertThat(count("spring_session")).isZero();
        assertThat(browser.post(LOGIN, credentials("asha@example.com", PASSWORD)).status()).isEqualTo(200);
    }

    @Test
    void loggingOutAffectsOnlyThatSession() {
        var laptop = register("asha@example.com");
        var phone = browser();
        phone.post(LOGIN, credentials("asha@example.com", PASSWORD));

        laptop.post(LOGOUT, "");

        assertThat(phone.get(ME).status()).isEqualTo(200);
    }

    @Test
    void loggingOutTwiceIsHarmless() {
        assertThat(browser().post(LOGOUT, "").status()).isEqualTo(204);
    }

    // CSRF

    @ParameterizedTest
    @ValueSource(strings = {REGISTER, LOGIN, LOGOUT})
    void requestsWithoutTheRightCsrfTokenAreRejected(String path) {
        var browser = register("asha@example.com");
        browser.get(ME);
        var body = path.equals(REGISTER)
                ? registration("other@example.com", "Other", PASSWORD) : credentials("asha@example.com", PASSWORD);

        for (var token : new String[] {null, UUID.randomUUID().toString()}) {
            var response = browser.send("POST", path, body, token);
            assertThat(response.status()).isEqualTo(403);
            assertThat(response.<String>json("$.code")).isEqualTo("CSRF_TOKEN_INVALID");
        }
        assertThat(browser.get(ME).status()).isEqualTo(200);
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void theCsrfTokenChangesAtLogin() {
        register("asha@example.com");
        var browser = browser();
        browser.get(ME);
        var before = browser.cookies.get("XSRF-TOKEN");

        browser.post(LOGIN, credentials("asha@example.com", PASSWORD));
        browser.get(ME);

        assertThat(before).isNotNull();
        assertThat(browser.cookies.get("XSRF-TOKEN")).isNotNull().isNotEqualTo(before);
    }

    // Access without a login

    @Test
    void anonymousRequestsAreRejectedWithoutCreatingASession() {
        for (var path : List.of(ME, "/api/v1/organizations", "/actuator/env", "/")) {
            var response = browser().get(path);
            assertThat(response.status()).isEqualTo(401);
            assertThat(response.<String>json("$.code")).isEqualTo("NOT_LOGGED_IN");
            assertThat(response.setCookie("SESSION")).isNull();
        }
        assertThat(count("spring_session")).isZero();
    }

    // Rate limiting

    @Test
    void fiveWrongPasswordsBlockEvenTheRightOne() {
        register("asha@example.com");
        register("ravi@example.com");
        for (int i = 0; i < 5; i++) {
            assertThat(browser().post(LOGIN, credentials("asha@example.com", "wrong")).status()).isEqualTo(401);
        }

        var blocked = browser().post(LOGIN, credentials("asha@example.com", PASSWORD));

        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.<String>json("$.code")).isEqualTo("TOO_MANY_ATTEMPTS");
        assertThat(blocked.raw().headers().firstValueAsLong("Retry-After").orElseThrow()).isBetween(1L, 901L);
        assertThat(browser().post(LOGIN, credentials("ravi@example.com", PASSWORD)).status()).isEqualTo(200);
    }

    @Test
    void anInventedAddressDoesNotAvoidTheLimit() {
        register("asha@example.com");
        for (int i = 0; i < 5; i++) {
            assertThat(browser().forwardedFor("203.0.113." + i)
                    .post(LOGIN, credentials("asha@example.com", "wrong")).status()).isEqualTo(401);
        }
        assertThat(browser().forwardedFor("203.0.113.9")
                .post(LOGIN, credentials("asha@example.com", PASSWORD)).status()).isEqualTo(429);
    }

    @Test
    void parallelGuessesCannotExceedTheLimit() throws Exception {
        register("asha@example.com");
        var statuses = inParallel(20, () ->
                browser().post(LOGIN, credentials("asha@example.com", "wrong")).status());

        assertThat(statuses).containsOnly(401, 429);
        assertThat(statuses.stream().filter(s -> s == 401)).hasSize(5);
    }

    @Test
    void aSuccessfulLoginClearsEarlierMistakes() {
        register("asha@example.com");
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 4; i++) {
                assertThat(browser().post(LOGIN, credentials("asha@example.com", "wrong")).status()).isEqualTo(401);
            }
            assertThat(browser().post(LOGIN, credentials("asha@example.com", PASSWORD)).status()).isEqualTo(200);
        }
    }

    @Test
    void oneAddressCannotTryManyAccounts() {
        for (int i = 0; i < 50; i++) {
            assertThat(browser().post(LOGIN, credentials("user" + i + "@example.com", "wrong")).status())
                    .isEqualTo(401);
        }
        assertThat(browser().post(LOGIN, credentials("another@example.com", "wrong")).status()).isEqualTo(429);
    }

    @Test
    void registrationsFromOneAddressAreLimited() {
        for (int i = 0; i < 20; i++) {
            assertThat(browser().post(REGISTER, registration("user" + i + "@example.com", "User", PASSWORD)).status())
                    .isEqualTo(201);
        }
        assertThat(browser().post(REGISTER, registration("last@example.com", "User", PASSWORD)).status())
                .isEqualTo(429);
    }

    // Helpers

    private Browser browser() {
        return new Browser(port);
    }

    private Browser withSession(String session) {
        var browser = browser();
        browser.cookies.put("SESSION", session);
        return browser;
    }

    private Browser register(String email) {
        var browser = browser();
        assertThat(browser.post(REGISTER, registration(email, "Test User", PASSWORD)).status()).isEqualTo(201);
        return browser;
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static <T> List<T> inParallel(int times, Callable<T> task) throws Exception {
        try (var pool = Executors.newFixedThreadPool(times)) {
            var futures = pool.invokeAll(IntStream.range(0, times).mapToObj(i -> task).toList());
            var results = new ArrayList<T>();
            for (var future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private static String registration(String email, String name, String password) {
        return "{\"email\":\"%s\",\"displayName\":\"%s\",\"password\":\"%s\"}".formatted(email, name, password);
    }

    private static String credentials(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }
}
