package com.finguard.reporting.internal;

import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import com.finguard.reporting.internal.ReportResponses.AgingReport;
import com.finguard.reporting.internal.ReportResponses.CorrectionPage;
import com.finguard.reporting.internal.ReportResponses.SpendingReport;
import com.finguard.reporting.internal.ReportResponses.SummaryReport;
import com.finguard.reporting.internal.ReportService.Period;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/reports")
class ReportController {

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/summary")
    @RequiresPermission(Permission.VIEW_REPORTS)
    SummaryReport summary(@PathVariable UUID organizationId, @RequestParam LocalDate from,
            @RequestParam LocalDate to) {
        return reports.summary(organizationId, new Period(from, to));
    }

    @GetMapping("/receivables-aging")
    @RequiresPermission(Permission.VIEW_REPORTS)
    AgingReport receivablesAging(@PathVariable UUID organizationId) {
        return reports.receivablesAging(organizationId);
    }

    @GetMapping("/spending")
    @RequiresPermission(Permission.VIEW_REPORTS)
    SpendingReport spending(@PathVariable UUID organizationId, @RequestParam LocalDate from,
            @RequestParam LocalDate to) {
        return reports.spending(organizationId, new Period(from, to));
    }

    @GetMapping("/corrections")
    @RequiresPermission(Permission.VIEW_REPORTS)
    CorrectionPage corrections(@PathVariable UUID organizationId, @RequestParam LocalDate from,
            @RequestParam LocalDate to, @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return reports.corrections(organizationId, new Period(from, to), page);
    }
}
