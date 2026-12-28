package com.finguard.organization.internal;

import com.finguard.audit.AuditLog;
import com.finguard.identity.CurrentUser;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import com.finguard.organization.Role;
import com.finguard.shared.IndianState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class OrganizationController {

    private static final int AUDIT_PAGE_SIZE = 50;

    private final OrganizationService organizations;
    private final MemberService members;
    private final AuditLog audit;

    OrganizationController(OrganizationService organizations, MemberService members, AuditLog audit) {
        this.organizations = organizations;
        this.members = members;
        this.audit = audit;
    }

    record State(String code, String name) {
    }

    record AddMemberRequest(
            @NotBlank(message = "Enter an email address.") String email,
            @NotNull(message = "Choose a role.") Role role) {
    }

    record ChangeRoleRequest(@NotNull(message = "Choose a role.") Role role) {
    }

    @GetMapping("/states")
    List<State> states() {
        return IndianState.all().stream().map(state -> new State(state.code(), state.displayName())).toList();
    }

    @GetMapping("/organizations")
    List<OrganizationSummary> list(@AuthenticationPrincipal CurrentUser user) {
        return organizations.listFor(user.id());
    }

    @PostMapping("/organizations")
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationResponse create(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody BusinessDetails body) {
        return organizations.create(user.id(), body);
    }

    @GetMapping("/organizations/{organizationId}")
    @RequiresPermission(Permission.VIEW_BUSINESS)
    OrganizationResponse get(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user) {
        return organizations.get(organizationId, user.id());
    }

    @PutMapping("/organizations/{organizationId}")
    @RequiresPermission(Permission.EDIT_BUSINESS)
    OrganizationResponse update(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @RequestParam long version, @Valid @RequestBody BusinessDetails body) {
        return organizations.update(organizationId, user.id(), version, body);
    }

    @GetMapping("/organizations/{organizationId}/members")
    @RequiresPermission(Permission.VIEW_MEMBERS)
    List<MemberResponse> members(@PathVariable UUID organizationId) {
        return members.list(organizationId);
    }

    @PostMapping("/organizations/{organizationId}/members")
    @RequiresPermission(Permission.MANAGE_MEMBERS)
    @ResponseStatus(HttpStatus.CREATED)
    MemberResponse addMember(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody AddMemberRequest body) {
        return members.add(organizationId, user.id(), body.email(), body.role());
    }

    @PutMapping("/organizations/{organizationId}/members/{userId}")
    @RequiresPermission(Permission.MANAGE_MEMBERS)
    MemberResponse changeRole(@PathVariable UUID organizationId, @PathVariable UUID userId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ChangeRoleRequest body) {
        return members.changeRole(organizationId, user.id(), userId, body.role());
    }

    @DeleteMapping("/organizations/{organizationId}/members/{userId}")
    @RequiresPermission(Permission.MANAGE_MEMBERS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID organizationId, @PathVariable UUID userId,
            @AuthenticationPrincipal CurrentUser user) {
        members.remove(organizationId, user.id(), userId);
    }

    @GetMapping("/organizations/{organizationId}/audit-events")
    @RequiresPermission(Permission.VIEW_AUDIT_LOG)
    AuditLog.Page auditEvents(@PathVariable UUID organizationId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return audit.list(organizationId, page, AUDIT_PAGE_SIZE);
    }
}
