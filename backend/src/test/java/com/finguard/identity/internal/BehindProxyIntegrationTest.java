package com.finguard.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import com.finguard.TestDatabase;
import com.finguard.TestcontainersConfiguration;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The setting that compose.demo.yaml uses, because Nginx stands between the visitor and the backend. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "server.forward-headers-strategy=native")
@Import(TestcontainersConfiguration.class)
class BehindProxyIntegrationTest {

    private static final String WRONG_PASSWORD = """
            {"email": "asha@example.com", "password": "wrong"}""";

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    @BeforeEach
    void clearDatabase() throws SQLException {
        TestDatabase.clear(postgres);
    }

    @Test
    void wrongPasswordsBlockOnlyTheVisitorWhoSentThem() {
        for (int i = 0; i < 5; i++) {
            assertThat(login("203.0.113.1")).isEqualTo(401);
        }
        assertThat(login("203.0.113.1")).isEqualTo(429);
        assertThat(login("203.0.113.2")).isEqualTo(401);
    }

    private int login(String address) {
        return new Browser(port).forwardedFor(address).post("/api/v1/auth/login", WRONG_PASSWORD).status();
    }
}
