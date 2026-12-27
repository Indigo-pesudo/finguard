package com.finguard.organization;

import static com.finguard.organization.Role.ACCOUNTANT;
import static com.finguard.organization.Role.OWNER;
import static com.finguard.organization.Role.VIEWER;

import java.util.Set;

/** The permission matrix from section 2 of docs/architecture.md. Each phase adds its own rows. */
public enum Permission {

    VIEW_BUSINESS(OWNER, ACCOUNTANT, VIEWER),
    EDIT_BUSINESS(OWNER),
    VIEW_MEMBERS(OWNER, ACCOUNTANT, VIEWER),
    MANAGE_MEMBERS(OWNER),
    VIEW_AUDIT_LOG(OWNER);

    private final Set<Role> roles;

    Permission(Role... roles) {
        this.roles = Set.of(roles);
    }

    public boolean allows(Role role) {
        return roles.contains(role);
    }
}
