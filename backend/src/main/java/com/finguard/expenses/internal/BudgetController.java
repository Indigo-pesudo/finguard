package com.finguard.expenses.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/budgets")
class BudgetController {

    private final BudgetService budgets;

    BudgetController(BudgetService budgets) {
        this.budgets = budgets;
    }

    /** Any day of {@code month} means that month. */
    @GetMapping
    @RequiresPermission(Permission.VIEW_EXPENSES)
    BudgetMonth month(@PathVariable UUID organizationId, @RequestParam LocalDate month) {
        return budgets.month(organizationId, month);
    }

    @PutMapping("/{categoryId}")
    @RequiresPermission(Permission.EDIT_BUDGETS)
    BudgetMonth set(@PathVariable UUID organizationId, @PathVariable UUID categoryId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody BudgetRequest body) {
        return budgets.set(organizationId, user.id(), categoryId, body);
    }
}
