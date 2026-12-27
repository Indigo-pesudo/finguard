package com.finguard.organization.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.identity.UserDirectory;
import com.finguard.identity.UserDirectory.UserSummary;
import com.finguard.organization.OrganizationAccess;
import com.finguard.organization.Permission;
import com.finguard.organization.Role;
import com.finguard.shared.ApiException;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages who belongs to a business. Every change locks the business first, so two changes at once
 * cannot leave it without an Owner.
 */
@Service
class MemberService {

    static final String RECORD_TYPE = "MEMBER";

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final OrganizationAccess access;
    private final UserDirectory users;
    private final AuditLog audit;
    private final Clock clock;

    MemberService(OrganizationRepository organizations, MembershipRepository memberships, OrganizationAccess access,
            UserDirectory users, AuditLog audit, Clock clock) {
        this.organizations = organizations;
        this.memberships = memberships;
        this.access = access;
        this.users = users;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(UUID organizationId) {
        var members = memberships.findByOrganizationId(organizationId);
        var details = users.findAll(members.stream().map(Membership::getUserId).toList());
        return members.stream()
                .map(member -> MemberResponse.from(details.get(member.getUserId()), member.getRole()))
                .sorted(Comparator.comparing(MemberResponse::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(MemberResponse::email))
                .toList();
    }

    @Transactional
    public MemberResponse add(UUID organizationId, UUID actorId, String email, Role role) {
        lock(organizationId, actorId);
        var user = users.findByEmail(email).orElseThrow(() -> ApiException.invalidField("email",
                "No FinGuard account uses this email. Ask them to register first."));
        if (memberships.findByOrganizationIdAndUserId(organizationId, user.id()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_A_MEMBER", "This person is already a member.");
        }
        memberships.save(new Membership(organizationId, user.id(), role, clock.instant()));
        record(organizationId, actorId, "MEMBER_ADDED", user, null, role);
        return MemberResponse.from(user, role);
    }

    @Transactional
    public MemberResponse changeRole(UUID organizationId, UUID actorId, UUID userId, Role role) {
        lock(organizationId, actorId);
        var member = find(organizationId, userId);
        var user = users.get(userId);
        var before = member.getRole();
        if (before != role) {
            keepAnOwner(member);
            member.setRole(role);
            record(organizationId, actorId, "MEMBER_ROLE_CHANGED", user, before, role);
        }
        return MemberResponse.from(user, role);
    }

    @Transactional
    public void remove(UUID organizationId, UUID actorId, UUID userId) {
        lock(organizationId, actorId);
        var member = find(organizationId, userId);
        keepAnOwner(member);
        memberships.delete(member);
        record(organizationId, actorId, "MEMBER_REMOVED", users.get(userId), member.getRole(), null);
    }

    private void lock(UUID organizationId, UUID actorId) {
        organizations.findAndLock(organizationId).orElseThrow();
        // Checked again while holding the lock, in case the user's role has just been changed.
        access.require(organizationId, actorId, Permission.MANAGE_MEMBERS);
    }

    private Membership find(UUID organizationId, UUID userId) {
        return memberships.findByOrganizationIdAndUserId(organizationId, userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This person is not a member."));
    }

    /** Call before an Owner loses that role. */
    private void keepAnOwner(Membership member) {
        if (member.getRole() == Role.OWNER
                && memberships.countByOrganizationIdAndRole(member.getOrganizationId(), Role.OWNER) == 1) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "LAST_OWNER",
                    "A business needs at least one Owner. Make someone else an Owner first.");
        }
    }

    private void record(UUID organizationId, UUID actorId, String action, UserSummary user, Role before, Role after) {
        // The email shows who was affected. It only has a "before" or "after" when they join or leave.
        audit.record(organizationId, actorId, action, RECORD_TYPE, user.id(), Map.of(
                "email", new Change(before == null ? null : user.email(), after == null ? null : user.email()),
                "role", new Change(before, after)));
    }
}
