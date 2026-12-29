package com.finguard.expenses.internal;

import com.finguard.expenses.internal.RecurringExpenseResponse.RecurringBills;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/recurring-expenses")
class RecurringExpenseController {

    private final RecurringExpenseService recurring;

    RecurringExpenseController(RecurringExpenseService recurring) {
        this.recurring = recurring;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_EXPENSES)
    List<RecurringExpenseResponse> list(@PathVariable UUID organizationId) {
        return recurring.list(organizationId);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_EXPENSES)
    @ResponseStatus(HttpStatus.CREATED)
    RecurringExpenseResponse create(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody RecurringExpenseDetails body) {
        return recurring.create(organizationId, user.id(), body);
    }

    @GetMapping("/{recurringExpenseId}")
    @RequiresPermission(Permission.VIEW_EXPENSES)
    RecurringExpenseResponse get(@PathVariable UUID organizationId, @PathVariable UUID recurringExpenseId) {
        return recurring.get(organizationId, recurringExpenseId);
    }

    @PutMapping("/{recurringExpenseId}")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    RecurringExpenseResponse update(@PathVariable UUID organizationId, @PathVariable UUID recurringExpenseId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version,
            @Valid @RequestBody RecurringExpenseDetails body) {
        return recurring.update(organizationId, user.id(), recurringExpenseId, version, body);
    }

    @GetMapping("/{recurringExpenseId}/expenses")
    @RequiresPermission(Permission.VIEW_EXPENSES)
    RecurringBills bills(@PathVariable UUID organizationId, @PathVariable UUID recurringExpenseId) {
        return recurring.bills(organizationId, recurringExpenseId);
    }
}
