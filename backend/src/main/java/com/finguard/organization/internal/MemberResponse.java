package com.finguard.organization.internal;

import com.finguard.identity.UserDirectory.UserSummary;
import com.finguard.organization.Role;
import java.util.UUID;

record MemberResponse(UUID userId, String email, String displayName, Role role) {

    static MemberResponse from(UserSummary user, Role role) {
        return new MemberResponse(user.id(), user.email(), user.displayName(), role);
    }
}
