package com.finguard.identity;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

/**
 * The logged-in user, as stored in the session. Controllers in any module can receive it with
 * {@code @AuthenticationPrincipal}. It holds only the ID, so sessions never contain stale details.
 */
public record CurrentUser(UUID id) implements Principal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Override
    public String getName() {
        return id.toString();
    }
}
