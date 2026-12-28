package com.finguard.identity.internal;

import java.util.UUID;

record UserResponse(UUID id, String email, String displayName) {

    static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName());
    }
}
