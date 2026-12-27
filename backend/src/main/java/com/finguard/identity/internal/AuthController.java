package com.finguard.identity.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.shared.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Logout is handled by Spring Security: see SecurityConfiguration. */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final AccountService accounts;
    private final LoginSessions sessions;

    AuthController(AccountService accounts, LoginSessions sessions) {
        this.accounts = accounts;
        this.sessions = sessions;
    }

    /** Creates the account and logs the user in. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        var user = accounts.register(body, request.getRemoteAddr());
        sessions.start(user, request, response);
        return UserResponse.from(user);
    }

    @PostMapping("/login")
    UserResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        var user = accounts.login(body, request.getRemoteAddr());
        sessions.start(user, request, response);
        return UserResponse.from(user);
    }

    @GetMapping("/me")
    UserResponse me(@AuthenticationPrincipal CurrentUser current) {
        return accounts.find(current.id()).map(UserResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "NOT_LOGGED_IN", "Log in to continue."));
    }
}
