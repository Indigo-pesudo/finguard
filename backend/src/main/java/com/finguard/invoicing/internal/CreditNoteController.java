package com.finguard.invoicing.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.invoicing.internal.CreditNoteResponse.CreditPreview;
import com.finguard.invoicing.internal.CreditNoteResponse.CreditableInvoice;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}")
class CreditNoteController {

    private final CreditNoteService creditNotes;

    CreditNoteController(CreditNoteService creditNotes) {
        this.creditNotes = creditNotes;
    }

    @GetMapping("/invoices/{invoiceId}/credit-notes")
    @RequiresPermission(Permission.VIEW_INVOICES)
    List<CreditNoteResponse> list(@PathVariable UUID organizationId, @PathVariable UUID invoiceId) {
        return creditNotes.list(organizationId, invoiceId);
    }

    @GetMapping("/invoices/{invoiceId}/creditable")
    @RequiresPermission(Permission.ISSUE_INVOICES)
    CreditableInvoice creditable(@PathVariable UUID organizationId, @PathVariable UUID invoiceId) {
        return creditNotes.creditable(organizationId, invoiceId);
    }

    /** Saves nothing. */
    @PostMapping("/invoices/{invoiceId}/credit-notes/preview")
    @RequiresPermission(Permission.ISSUE_INVOICES)
    CreditPreview preview(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @Valid @RequestBody CreditNoteDetails body) {
        return creditNotes.preview(organizationId, invoiceId, body);
    }

    @PostMapping("/invoices/{invoiceId}/credit-notes")
    @RequiresPermission(Permission.ISSUE_INVOICES)
    @ResponseStatus(HttpStatus.CREATED)
    CreditNoteResponse issue(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreditNoteDetails body) {
        return creditNotes.issue(organizationId, user.id(), invoiceId, idempotencyKey, body);
    }

    @GetMapping("/credit-notes/{creditNoteId}")
    @RequiresPermission(Permission.VIEW_INVOICES)
    CreditNoteResponse get(@PathVariable UUID organizationId, @PathVariable UUID creditNoteId) {
        return creditNotes.get(organizationId, creditNoteId);
    }

    @PostMapping("/credit-notes/{creditNoteId}/void")
    @RequiresPermission(Permission.VOID_INVOICES)
    CreditNoteResponse voidIt(@PathVariable UUID organizationId, @PathVariable UUID creditNoteId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ReverseRequest body) {
        return creditNotes.voidIt(organizationId, user.id(), creditNoteId, body.reason());
    }
}
