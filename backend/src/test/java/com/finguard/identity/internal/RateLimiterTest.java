package com.finguard.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finguard.TestcontainersConfiguration;
import com.finguard.shared.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RateLimiterTest {

    private static final Instant START = Instant.parse("2026-12-26T18:00:00Z");

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clear() {
        jdbc.sql("DELETE FROM rate_limits").update();
    }

    @Test
    void theWindowEndsExactlyFifteenMinutesAfterTheFirstAttempt() {
        at(Duration.ZERO).acquire("k", 1);

        assertThatThrownBy(() -> at(Duration.ofMinutes(15).minusSeconds(1)).acquire("k", 1))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(429);
                    assertThat(e.getHeaders().getFirst("Retry-After")).isEqualTo("2");
                });
        at(Duration.ofMinutes(15)).acquire("k", 1);
    }

    @Test
    void expiredRowsAreDeletedAndKeysAreStoredAsHashes() {
        at(Duration.ZERO).acquire("old@example.com", 1);
        at(Duration.ofMinutes(16)).acquire("new@example.com", 1);

        assertThat(jdbc.sql("SELECT key_hash FROM rate_limits").query(String.class).list())
                .singleElement().asString().matches("[0-9a-f]{64}");
    }

    private RateLimiter at(Duration afterStart) {
        return new RateLimiter(jdbc, Clock.fixed(START.plus(afterStart), ZoneOffset.UTC));
    }
}
