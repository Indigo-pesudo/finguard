package com.finguard.insights.internal;

import static com.finguard.invoicing.InvoiceApi.create;
import static com.finguard.organization.BusinessApi.ORGANIZATIONS;
import static com.finguard.organization.BusinessApi.createBusiness;
import static com.finguard.organization.BusinessApi.register;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import com.finguard.insights.internal.AlertIntegrationTest.ChosenClock;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AlertIntegrationTest.ChosenTime.class})
class CashBalanceIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    ChosenClock clock;

    @Autowired
    JdbcTemplate jdbc;

    private Browser asha;
    private String shop;
    private String balances;

    @BeforeEach
    void setUp() throws SQLException {
        clock.now = Instant.parse("2026-12-28T06:30:00Z");
        TestDatabase.clear(postgres);
        asha = register(port, "Asha");
        shop = ORGANIZATIONS + "/" + createBusiness(asha, "Asha Traders");
        balances = shop + "/cash-balances";
    }

    @Test
    void theOneEnteredLastComesFirstWhateverItsDate() {
        create(asha, balances, balance("2026-12-28", "150000.5"));
        create(asha, balances, balance("2026-12-20", "-2500"));
        assertThat(asha.get(balances).<List<String>>json("$.balances[*].amount"))
                .containsExactly("-2500.00", "150000.50");
        assertThat(asha.get(balances).<List<String>>json("$.balances[*].balanceOn"))
                .containsExactly("2026-12-20", "2026-12-28");
        var events = asha.get(shop + "/audit-events");
        assertThat(events.<String>json("$.events[0].action")).isEqualTo("CASH_BALANCE_ENTERED");
        assertThat(events.<String>json("$.events[0].changes.cashBalance.after")).isEqualTo("-2500.00");
    }

    @Test
    void theDateCanBeTodayInIndiaButNotLater() {
        clock.now = Instant.parse("2026-12-28T18:29:59Z");
        assertFieldError(asha.post(balances, balance("2026-12-29", "1")), "balanceOn");
        clock.now = Instant.parse("2026-12-28T18:30:00Z");
        create(asha, balances, balance("2026-12-29", "0"));
        assertFieldError(asha.post(balances, balance("0206-12-29", "1")), "balanceOn");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1.001", "1e5", "1,000", "--1", "1000000000000"})
    void refusesAWrongAmount(String amount) {
        assertFieldError(asha.post(balances, balance("2026-12-28", amount)), "amount");
        assertThat(asha.get(balances).<List<Object>>json("$.balances")).isEmpty();
    }

    @Test
    void listsTwentyAtATime() {
        for (int i = 1; i <= CashBalances.PAGE_SIZE + 1; i++) {
            create(asha, balances, balance("2026-12-28", String.valueOf(i)));
        }
        var first = asha.get(balances);
        assertThat(first.<List<String>>json("$.balances[*].amount")).hasSize(20).startsWith("21.00", "20.00");
        assertThat(first.<Boolean>json("$.hasMore")).isTrue();
        assertThat(asha.get(balances + "?page=1").<List<String>>json("$.balances[*].amount")).containsExactly("1.00");
        assertThat(asha.get(balances + "?page=1").<Boolean>json("$.hasMore")).isFalse();
    }

    @Test
    void nothingIsSavedWhenTheActivityLogFails() throws SQLException {
        TestDatabase.execute(postgres, "ALTER TABLE audit_events ADD CONSTRAINT break_it"
                + " CHECK (action <> 'CASH_BALANCE_ENTERED') NOT VALID");
        try {
            assertThat(asha.post(balances, balance("2026-12-28", "1")).status()).isEqualTo(500);
        } finally {
            TestDatabase.execute(postgres, "ALTER TABLE audit_events DROP CONSTRAINT break_it");
        }
        assertThat(asha.get(balances).<List<Object>>json("$.balances")).isEmpty();
    }

    @Test
    void theDatabaseRefusesToChangeOrDeleteABalance() {
        for (var sql : List.of("UPDATE cash_balance_snapshots SET amount = 1", "DELETE FROM cash_balance_snapshots")) {
            assertThatThrownBy(() -> jdbc.update(sql)).hasMessageContaining("permission denied");
        }
    }

    private static String balance(String date, String amount) {
        return "{\"balanceOn\": \"%s\", \"amount\": \"%s\"}".formatted(date, amount);
    }

    private static void assertFieldError(Browser.Response response, String field) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.<Map<String, String>>json("$.errors")).containsOnlyKeys(field);
    }
}
