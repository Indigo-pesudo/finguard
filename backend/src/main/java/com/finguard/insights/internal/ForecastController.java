package com.finguard.insights.internal;

import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/forecast")
class ForecastController {

    private final ForecastService forecasts;

    ForecastController(ForecastService forecasts) {
        this.forecasts = forecasts;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_FORECASTS)
    ForecastResponse forecast(@PathVariable UUID organizationId) {
        return forecasts.forecast(organizationId);
    }
}
