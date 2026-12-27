package com.finguard.identity.internal;

import com.finguard.shared.ApiException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Registers users and checks their passwords. */
@Service
class AccountService {

    static final int LOGIN_LIMIT_PER_ACCOUNT_AND_ADDRESS = 5;
    static final int LOGIN_LIMIT_PER_ADDRESS = 50;
    static final int REGISTRATION_LIMIT_PER_ADDRESS = 20;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final RateLimiter limiter;
    private final Clock clock;
    private final String dummyHash;

    AccountService(UserRepository users, PasswordEncoder passwords, RateLimiter limiter, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.limiter = limiter;
        this.clock = clock;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    User register(RegisterRequest request, String address) {
        limiter.acquire("register|" + address, REGISTRATION_LIMIT_PER_ADDRESS);
        var user = new User(request.email(), request.displayName(), passwords.encode(request.password()),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Relying on the constraint also covers two registrations at the same moment.
            if (e.getCause() instanceof ConstraintViolationException violation
                    && "uq_users_email".equals(violation.getConstraintName())) {
                throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN",
                        "An account with this email already exists.");
            }
            throw e;
        }
    }

    User login(LoginRequest request, String address) {
        var addressKey = "login|" + address;
        var accountKey = "login|" + address + "|" + request.email();
        limiter.acquire(addressKey, LOGIN_LIMIT_PER_ADDRESS);
        limiter.acquire(accountKey, LOGIN_LIMIT_PER_ACCOUNT_AND_ADDRESS);

        // An unknown email takes the same time and gives the same answer as a wrong password.
        var user = users.findByEmail(request.email());
        var correct = passwords.matches(request.password(), user.map(User::getPasswordHash).orElse(dummyHash));
        if (user.isEmpty() || !correct) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Wrong email or password.");
        }
        limiter.reset(accountKey);
        limiter.refund(addressKey);
        return user.get();
    }

    Optional<User> find(UUID id) {
        return users.findById(id);
    }
}
