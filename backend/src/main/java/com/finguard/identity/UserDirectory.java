package com.finguard.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** How other modules look up users. */
public interface UserDirectory {

    Optional<UserSummary> findByEmail(String email);

    Map<UUID, UserSummary> findAll(Collection<UUID> ids);

    /** For a user known to exist, such as the logged-in one. */
    UserSummary get(UUID id);

    record UserSummary(UUID id, String email, String displayName) {
    }
}
