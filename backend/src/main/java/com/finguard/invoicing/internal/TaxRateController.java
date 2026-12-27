package com.finguard.invoicing.internal;

import com.finguard.identity.CurrentUser;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/tax-rates")
class TaxRateController {

    private final TaxRateService rates;

    TaxRateController(TaxRateService rates) {
        this.rates = rates;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_INVOICES)
    List<TaxRateResponse> list(@PathVariable UUID organizationId) {
        return rates.list(organizationId);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_TAX_RATES)
    @ResponseStatus(HttpStatus.CREATED)
    TaxRateResponse create(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody TaxRateDetails body) {
        return rates.create(organizationId, user.id(), body);
    }

    @PostMapping("/{taxRateId}/retire")
    @RequiresPermission(Permission.EDIT_TAX_RATES)
    TaxRateResponse retire(@PathVariable UUID organizationId, @PathVariable UUID taxRateId,
            @AuthenticationPrincipal CurrentUser user) {
        return rates.retire(organizationId, user.id(), taxRateId);
    }
}
