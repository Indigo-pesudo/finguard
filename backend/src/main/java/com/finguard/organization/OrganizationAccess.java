package com.finguard.organization;

import java.util.UUID;

/** Decides what a user may do in a business. */
public interface OrganizationAccess {

    /**
     * Returns the user's role, or throws. Someone who is not a member gets 404, so they cannot learn
     * that the business exists. A member whose role is not enough gets 403.
     */
    Role require(UUID organizationId, UUID userId, Permission permission);
}
