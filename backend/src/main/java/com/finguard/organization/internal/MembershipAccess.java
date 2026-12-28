package com.finguard.organization.internal;

import com.finguard.organization.OrganizationAccess;
import com.finguard.organization.Permission;
import com.finguard.organization.Role;
import com.finguard.shared.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
class MembershipAccess implements OrganizationAccess {

    private final MembershipRepository memberships;

    MembershipAccess(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    @Override
    public Role require(UUID organizationId, UUID userId, Permission permission) {
        var role = memberships.findByOrganizationIdAndUserId(organizationId, userId)
                .map(Membership::getRole)
                .orElseThrow(MembershipAccess::notFound);
        if (!permission.allows(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Your role does not allow this.");
        }
        return role;
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                "This business does not exist, or you are not a member.");
    }
}
