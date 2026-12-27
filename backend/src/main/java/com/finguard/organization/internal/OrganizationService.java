package com.finguard.organization.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.organization.OrganizationAccess;
import com.finguard.organization.Permission;
import com.finguard.organization.Role;
import com.finguard.shared.ApiException;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates, lists and edits businesses. */
@Service
class OrganizationService {

    static final String RECORD_TYPE = "ORGANIZATION";

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final OrganizationAccess access;
    private final AuditLog audit;
    private final Clock clock;

    OrganizationService(OrganizationRepository organizations, MembershipRepository memberships,
            OrganizationAccess access, AuditLog audit, Clock clock) {
        this.organizations = organizations;
        this.memberships = memberships;
        this.access = access;
        this.audit = audit;
        this.clock = clock;
    }

    /** The creator becomes the first Owner. */
    @Transactional
    public OrganizationResponse create(UUID userId, BusinessDetails details) {
        details.check();
        // Flushed at once, because the audit event is written with plain SQL and refers to this row.
        var organization = organizations.saveAndFlush(new Organization(details, clock.instant()));
        memberships.save(new Membership(organization.getId(), userId, Role.OWNER, clock.instant()));

        var changes = new LinkedHashMap<String, Change>();
        organization.values().forEach((field, value) -> changes.put(field, new Change(null, value)));
        audit.record(organization.getId(), userId, "ORGANIZATION_CREATED", RECORD_TYPE, organization.getId(), changes);
        return OrganizationResponse.from(organization, Role.OWNER);
    }

    @Transactional(readOnly = true)
    public List<OrganizationSummary> listFor(UUID userId) {
        var roles = memberships.findByUserId(userId).stream()
                .collect(Collectors.toMap(Membership::getOrganizationId, Function.identity()));
        return organizations.findAllById(roles.keySet()).stream()
                .map(o -> new OrganizationSummary(o.getId(), o.getLegalName(), roles.get(o.getId()).getRole()))
                .sorted(Comparator.comparing(OrganizationSummary::legalName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(OrganizationSummary::id))
                .toList();
    }

    @Transactional(readOnly = true)
    public OrganizationResponse get(UUID organizationId, UUID userId) {
        var role = access.require(organizationId, userId, Permission.VIEW_BUSINESS);
        return OrganizationResponse.from(organizations.findById(organizationId).orElseThrow(), role);
    }

    /** {@code expectedVersion} is the version the user was looking at, so no one's edit is lost unseen. */
    @Transactional
    public OrganizationResponse update(UUID organizationId, UUID userId, long expectedVersion,
            BusinessDetails details) {
        details.check();
        var organization = organizations.findAndLock(organizationId).orElseThrow();
        // Checked again while holding the lock, in case the user's role has just been changed.
        var role = access.require(organizationId, userId, Permission.EDIT_BUSINESS);
        if (organization.getVersion() != expectedVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "CHANGED_BY_SOMEONE_ELSE",
                    "Someone else changed these details. Reload the page and try again.");
        }
        var changes = organization.apply(details);
        if (!changes.isEmpty()) {
            organizations.flush();
            audit.record(organizationId, userId, "ORGANIZATION_UPDATED", RECORD_TYPE, organizationId, changes);
        }
        return OrganizationResponse.from(organization, role);
    }
}
