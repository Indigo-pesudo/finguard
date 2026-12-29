package com.finguard.insights.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.insights.internal.AlertResponse.AlertPage;
import com.finguard.insights.internal.AlertResponse.CheckResult;
import com.finguard.insights.internal.AlertResponse.LimitsResponse;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/alerts")
class AlertController {

    private final AlertService alerts;

    AlertController(AlertService alerts) {
        this.alerts = alerts;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_ALERTS)
    AlertPage list(@PathVariable UUID organizationId, @RequestParam(defaultValue = "OPEN") AlertStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return alerts.list(organizationId, status, page);
    }

    @PostMapping("/check")
    @RequiresPermission(Permission.MANAGE_ALERTS)
    CheckResult check(@PathVariable UUID organizationId) {
        return alerts.check(organizationId);
    }

    @GetMapping("/limits")
    @RequiresPermission(Permission.VIEW_ALERTS)
    LimitsResponse limits(@PathVariable UUID organizationId) {
        return alerts.limits(organizationId);
    }

    @PutMapping("/limits")
    @RequiresPermission(Permission.EDIT_ALERT_LIMITS)
    LimitsResponse updateLimits(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @RequestParam long version, @RequestBody AlertLimits body) {
        return alerts.updateLimits(organizationId, user.id(), version, body);
    }

    @PostMapping("/{alertId}/dismiss")
    @RequiresPermission(Permission.MANAGE_ALERTS)
    AlertResponse dismiss(@PathVariable UUID organizationId, @PathVariable UUID alertId,
            @AuthenticationPrincipal CurrentUser user) {
        return alerts.dismiss(organizationId, user.id(), alertId);
    }
}
