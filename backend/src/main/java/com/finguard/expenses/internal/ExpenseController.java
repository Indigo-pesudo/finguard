package com.finguard.expenses.internal;

import com.finguard.expenses.internal.ExpenseResponse.ExpensePage;
import com.finguard.expenses.internal.RecurringLink.LinkRequest;
import com.finguard.identity.CurrentUser;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/expenses")
class ExpenseController {

    private final ExpenseService expenses;

    ExpenseController(ExpenseService expenses) {
        this.expenses = expenses;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_EXPENSES)
    ExpensePage list(@PathVariable UUID organizationId,
            @RequestParam(required = false) @Nullable ExpenseFilter status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page) {
        return expenses.list(organizationId, status, page);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_EXPENSES)
    @ResponseStatus(HttpStatus.CREATED)
    ExpenseResponse record(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody ExpenseDetails body) {
        return expenses.record(organizationId, user.id(), idempotencyKey, body);
    }

    @GetMapping("/{expenseId}")
    @RequiresPermission(Permission.VIEW_EXPENSES)
    ExpenseResponse get(@PathVariable UUID organizationId, @PathVariable UUID expenseId) {
        return expenses.get(organizationId, expenseId);
    }

    @PutMapping("/{expenseId}")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ExpenseResponse update(@PathVariable UUID organizationId, @PathVariable UUID expenseId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version,
            @Valid @RequestBody ExpenseDetails body) {
        return expenses.update(organizationId, user.id(), expenseId, version, body);
    }

    /** Also for a paid expense: only what it belongs to changes. */
    @PutMapping("/{expenseId}/recurring")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ExpenseResponse link(@PathVariable UUID organizationId, @PathVariable UUID expenseId,
            @AuthenticationPrincipal CurrentUser user, @RequestParam long version,
            @Valid @RequestBody LinkRequest body) {
        return expenses.link(organizationId, user.id(), expenseId, version, body.recurring());
    }

    @PostMapping("/{expenseId}/mark-paid")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ExpenseResponse markPaid(@PathVariable UUID organizationId, @PathVariable UUID expenseId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody MarkPaidRequest body) {
        return expenses.markPaid(organizationId, user.id(), expenseId, body);
    }

    @PostMapping("/{expenseId}/reopen")
    @RequiresPermission(Permission.CORRECT_EXPENSES)
    ExpenseResponse reopen(@PathVariable UUID organizationId, @PathVariable UUID expenseId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CorrectionRequest body) {
        return expenses.reopen(organizationId, user.id(), expenseId, body);
    }

    @PostMapping("/{expenseId}/void")
    @RequiresPermission(Permission.CORRECT_EXPENSES)
    ExpenseResponse voidExpense(@PathVariable UUID organizationId, @PathVariable UUID expenseId,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CorrectionRequest body) {
        return expenses.voidExpense(organizationId, user.id(), expenseId, body);
    }
}
