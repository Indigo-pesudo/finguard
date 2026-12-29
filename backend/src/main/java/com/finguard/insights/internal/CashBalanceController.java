package com.finguard.insights.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.insights.internal.CashBalances.CashBalancePage;
import com.finguard.insights.internal.CashBalances.CashBalanceRequest;
import com.finguard.insights.internal.CashBalances.CashBalanceResponse;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/cash-balances")
class CashBalanceController {

    private final CashBalances balances;

    CashBalanceController(CashBalances balances) {
        this.balances = balances;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_CASH_BALANCES)
    CashBalancePage list(@PathVariable UUID organizationId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return balances.list(organizationId, page);
    }

    @PostMapping
    @RequiresPermission(Permission.ENTER_CASH_BALANCES)
    @ResponseStatus(HttpStatus.CREATED)
    CashBalanceResponse enter(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody CashBalanceRequest body) {
        return balances.enter(organizationId, user.id(), body);
    }
}
