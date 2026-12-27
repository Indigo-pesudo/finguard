package com.finguard.identity.internal;

import com.finguard.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Starts a login session after the password has been checked. */
@Component
class LoginSessions {

    private final SecurityContextRepository contexts;
    private final CsrfAuthenticationStrategy csrf;

    LoginSessions(SecurityContextRepository contexts, CsrfTokenRepository csrfTokens) {
        this.contexts = contexts;
        this.csrf = new CsrfAuthenticationStrategy(csrfTokens);
    }

    void start(User user, HttpServletRequest request, HttpServletResponse response) {
        // Always a new session: one planted before login (session fixation) must not become logged in.
        var previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                new CurrentUser(user.getId()), null, List.of());
        csrf.onAuthentication(authentication, request, response);

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
