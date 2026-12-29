package com.finguard.invoicing.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.invoicing.internal.TdsResponse.TdsYear;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}")
class TdsController {

    private final TdsService tds;

    TdsController(TdsService tds) {
        this.tds = tds;
    }

    /** {@code financialYear} is the year in which it starts: 2026 means April 2026 to March 2027. */
    @GetMapping("/tds-deductions")
    @RequiresPermission(Permission.VIEW_PAYMENTS)
    TdsYear year(@PathVariable UUID organizationId, @RequestParam @Min(1999) @Max(2099) int financialYear,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return tds.year(organizationId, financialYear, page);
    }

    @GetMapping("/invoices/{invoiceId}/tds-deductions")
    @RequiresPermission(Permission.VIEW_PAYMENTS)
    List<TdsResponse> ofInvoice(@PathVariable UUID organizationId, @PathVariable UUID invoiceId) {
        return tds.ofInvoice(organizationId, invoiceId);
    }

    @PostMapping("/invoices/{invoiceId}/tds-deductions")
    @RequiresPermission(Permission.RECORD_PAYMENTS)
    @ResponseStatus(HttpStatus.CREATED)
    TdsResponse record(@PathVariable UUID organizationId, @PathVariable UUID invoiceId,
            @AuthenticationPrincipal CurrentUser user, @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TdsDetails body) {
        return tds.record(organizationId, user.id(), invoiceId, idempotencyKey, body);
    }

    @PostMapping("/tds-deductions/{deductionId}/reverse")
    @RequiresPermission(Permission.REVERSE_PAYMENTS)
    TdsResponse reverse(@PathVariable UUID organizationId, @PathVariable UUID deductionId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ReverseRequest body) {
        return tds.reverse(organizationId, user.id(), deductionId, body.reason());
    }
}
