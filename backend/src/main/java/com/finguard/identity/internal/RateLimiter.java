package com.finguard.identity.internal;

import com.finguard.shared.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Allows a number of attempts per 15 minutes. Counts live in PostgreSQL, so a restart does not reset
 * them. An attempt is counted before the password is checked, so parallel guesses cannot slip through.
 */
@Component
class RateLimiter {

    static final Duration WINDOW = Duration.ofMinutes(15);

    private final JdbcClient jdbc;
    private final Clock clock;

    RateLimiter(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Counts one attempt, or throws 429 if the limit was already used up. */
    void acquire(String key, int limit) {
        var now = clock.instant();
        deleteExpired(now);
        var current = jdbc.sql("""
                        INSERT INTO rate_limits AS r (key_hash, window_started_at, attempts)
                        VALUES (:key, :now, 1)
                        ON CONFLICT (key_hash) DO UPDATE SET
                            attempts = CASE WHEN r.window_started_at <= :expired THEN 1 ELSE r.attempts + 1 END,
                            window_started_at = CASE WHEN r.window_started_at <= :expired
                                THEN excluded.window_started_at ELSE r.window_started_at END
                        RETURNING attempts, window_started_at""")
                .param("key", hash(key))
                .param("now", utc(now))
                .param("expired", utc(now.minus(WINDOW)))
                .query((row, n) -> new Current(row.getInt("attempts"),
                        row.getObject("window_started_at", OffsetDateTime.class).toInstant()))
                .single();
        if (current.attempts() > limit) {
            var wait = Duration.between(now, current.windowStartedAt().plus(WINDOW)).toSeconds() + 1;
            var tooMany = new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many attempts. Try again in a few minutes.");
            tooMany.getHeaders().set(HttpHeaders.RETRY_AFTER, Long.toString(wait));
            throw tooMany;
        }
    }

    /** Forgets all attempts for the key. */
    void reset(String key) {
        jdbc.sql("DELETE FROM rate_limits WHERE key_hash = :key").param("key", hash(key)).update();
    }

    /** Gives back one attempt, because it turned out to be legitimate. */
    void refund(String key) {
        jdbc.sql("UPDATE rate_limits SET attempts = greatest(attempts - 1, 0) WHERE key_hash = :key")
                .param("key", hash(key)).update();
    }

    private void deleteExpired(Instant now) {
        // SKIP LOCKED: simultaneous clean-ups must not wait for, or deadlock with, each other.
        jdbc.sql("""
                        DELETE FROM rate_limits WHERE key_hash IN (
                            SELECT key_hash FROM rate_limits WHERE window_started_at <= :expired
                            LIMIT 100 FOR UPDATE SKIP LOCKED)""")
                .param("expired", utc(now.minus(WINDOW))).update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static String hash(String key) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Current(int attempts, Instant windowStartedAt) {
    }
}
