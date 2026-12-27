package com.finguard.expenses.internal;

import com.finguard.expenses.internal.ExpenseCategoryService.CategoryRequest;
import com.finguard.expenses.internal.ExpenseCategoryService.CategoryResponse;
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
@RequestMapping("/api/v1/organizations/{organizationId}/expense-categories")
class ExpenseCategoryController {

    private final ExpenseCategoryService categories;

    ExpenseCategoryController(ExpenseCategoryService categories) {
        this.categories = categories;
    }

    @GetMapping
    @RequiresPermission(Permission.VIEW_EXPENSES)
    List<CategoryResponse> list(@PathVariable UUID organizationId) {
        return categories.list(organizationId);
    }

    @PostMapping
    @RequiresPermission(Permission.EDIT_EXPENSES)
    @ResponseStatus(HttpStatus.CREATED)
    CategoryResponse create(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody CategoryRequest body) {
        return categories.create(organizationId, user.id(), body.name());
    }

    @PostMapping("/{categoryId}/archive")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    CategoryResponse archive(@PathVariable UUID organizationId, @PathVariable UUID categoryId,
            @AuthenticationPrincipal CurrentUser user) {
        return categories.archive(organizationId, user.id(), categoryId);
    }

    @PostMapping("/{categoryId}/restore")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    CategoryResponse restore(@PathVariable UUID organizationId, @PathVariable UUID categoryId,
            @AuthenticationPrincipal CurrentUser user) {
        return categories.restore(organizationId, user.id(), categoryId);
    }
}
