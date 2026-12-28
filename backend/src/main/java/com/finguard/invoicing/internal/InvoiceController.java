package com.finguard.invoicing.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.invoicing.internal.InvoiceResponse.InvoicePage;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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
@RequestMapping("/api/v1/organizations/{organizationId}/invoices")
class InvoiceController {

    private final DraftInvoiceService drafts;
    private final InvoiceIssuanceService issuance;

    InvoiceController(DraftInvoiceService drafts, InvoiceIssuanceService issuance) {
        this.drafts = drafts;
        this.issuance = issuance;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_INVOICES)
    InvoicePage list(@PathVariable UUID organizationId,
            @RequestParam(required = false) @Nullable InvoiceFilter status,
            @RequestParam(required = false) @Nullable UUID customerId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return drafts.list(organizationId, status, customerId, page);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_DRAFT_INVOICES)
    @ResponseStatus(HttpStatus.CREATED)
    InvoiceResponse create(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody InvoiceDetails body) {
        return drafts.create(organizationId, user.id(), body);
    }

    @GetMapping("/{invoiceId}")
    @RequiresPermission(Permission.VIEW_INVOICES)
    InvoiceResponse get(@PathVariable UUID organizationId, @PathVariable UUID invoiceId) {
        return drafts.get(organizationId, invoiceId);
    }

    @PutMapping("/{invoiceId}")
    @RequiresPermission(Permission.EDIT_DRAFT_INVOICES)
    InvoiceResponse update(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version,
            @Valid @RequestBody InvoiceDetails body) {
        return drafts.update(organizationId, user.id(), invoiceId, version, body);
    }

    @DeleteMapping("/{invoiceId}")
    @RequiresPermission(Permission.EDIT_DRAFT_INVOICES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version) {
        drafts.delete(organizationId, user.id(), invoiceId, version);
    }

    @PostMapping("/{invoiceId}/issue")
    @RequiresPermission(Permission.ISSUE_INVOICES)
    InvoiceResponse issue(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody IssueRequest body) {
        return issuance.issue(organizationId, user.id(), invoiceId, body);
    }

    @PostMapping("/{invoiceId}/void")
    @RequiresPermission(Permission.VOID_INVOICES)
    InvoiceResponse voidInvoice(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody VoidRequest body) {
        return issuance.voidInvoice(organizationId, user.id(), invoiceId, body);
    }
}
