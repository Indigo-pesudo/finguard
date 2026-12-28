package com.finguard.contacts.internal;

import com.finguard.contacts.internal.ContactResponse.ContactPage;
import com.finguard.identity.CurrentUser;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/organizations/{organizationId}/contacts")
class ContactController {

    private final ContactService contacts;

    ContactController(ContactService contacts) {
        this.contacts = contacts;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_CONTACTS)
    ContactPage search(@PathVariable UUID organizationId,
            @RequestParam(defaultValue = "") @Size(max = 200) String search,
            @RequestParam(required = false) @Nullable ContactType type,
            @RequestParam(defaultValue = "false") boolean archived,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return contacts.search(organizationId, search, type, archived, page);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_CONTACTS)
    @ResponseStatus(HttpStatus.CREATED)
    ContactResponse create(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody ContactDetails body) {
        return contacts.create(organizationId, user.id(), body);
    }

    @GetMapping("/{contactId}")
    @RequiresPermission(Permission.VIEW_CONTACTS)
    ContactResponse get(@PathVariable UUID organizationId, @PathVariable UUID contactId) {
        return contacts.get(organizationId, contactId);
    }

    @PutMapping("/{contactId}")
    @RequiresPermission(Permission.EDIT_CONTACTS)
    ContactResponse update(@PathVariable UUID organizationId, @PathVariable UUID contactId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version,
            @Valid @RequestBody ContactDetails body) {
        return contacts.update(organizationId, user.id(), contactId, version, body);
    }

    @PostMapping("/{contactId}/archive")
    @RequiresPermission(Permission.EDIT_CONTACTS)
    ContactResponse archive(@PathVariable UUID organizationId, @PathVariable UUID contactId,
            @AuthenticationPrincipal CurrentUser user) {
        return contacts.archive(organizationId, user.id(), contactId);
    }

    @PostMapping("/{contactId}/restore")
    @RequiresPermission(Permission.EDIT_CONTACTS)
    ContactResponse restore(@PathVariable UUID organizationId, @PathVariable UUID contactId,
            @AuthenticationPrincipal CurrentUser user) {
        return contacts.restore(organizationId, user.id(), contactId);
    }
}
