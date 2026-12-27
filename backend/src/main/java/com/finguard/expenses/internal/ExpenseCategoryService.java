package com.finguard.expenses.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.shared.ApiException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExpenseCategoryService {

    private static final String RECORD_TYPE = "EXPENSE_CATEGORY";

    private final ExpenseCategoryRepository categories;
    private final AuditLog audit;
    private final Clock clock;

    ExpenseCategoryService(ExpenseCategoryRepository categories, AuditLog audit, Clock clock) {
        this.categories = categories;
        this.audit = audit;
        this.clock = clock;
    }

    record CategoryRequest(
            @NotBlank(message = "Enter a name.")
            @Size(max = 50, message = "Use a name of up to 50 characters.")
            String name) {

        CategoryRequest {
            name = name == null ? null : name.strip();
        }
    }

    record CategoryResponse(UUID id, String name, boolean archived) {

        static CategoryResponse from(ExpenseCategory category) {
            return new CategoryResponse(category.getId(), category.getName(), category.isArchived());
        }
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list(UUID organizationId) {
        return categories.findAll(organizationId).stream().map(CategoryResponse::from).toList();
    }

    @Transactional
    public CategoryResponse create(UUID organizationId, UUID userId, String name) {
        var category = save(new ExpenseCategory(organizationId, name, clock.instant()));
        audit.record(organizationId, userId, "EXPENSE_CATEGORY_CREATED", RECORD_TYPE, category.getId(),
                Change.between(Map.of(), Map.of("category", name)));
        return CategoryResponse.from(category);
    }

    /** Hides the category from new expenses. Archiving twice changes nothing. */
    @Transactional
    public CategoryResponse archive(UUID organizationId, UUID userId, UUID categoryId) {
        return setArchived(organizationId, userId, categoryId, true);
    }

    @Transactional
    public CategoryResponse restore(UUID organizationId, UUID userId, UUID categoryId) {
        return setArchived(organizationId, userId, categoryId, false);
    }

    private CategoryResponse setArchived(UUID organizationId, UUID userId, UUID categoryId, boolean archived) {
        var category = categories.findAndLock(organizationId, categoryId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This category does not exist."));
        if (category.isArchived() != archived) {
            category.setArchivedAt(archived ? clock.instant() : null);
            categories.flush();
            audit.record(organizationId, userId,
                    archived ? "EXPENSE_CATEGORY_ARCHIVED" : "EXPENSE_CATEGORY_RESTORED", RECORD_TYPE, categoryId,
                    Map.of("category", new Change(category.getName(), category.getName())));
        }
        return CategoryResponse.from(category);
    }

    private ExpenseCategory save(ExpenseCategory category) {
        try {
            return categories.saveAndFlush(category);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_expense_categories_name")) {
                throw ApiException.invalidField("name", "This category already exists. If it is archived, restore it.");
            }
            throw e;
        }
    }
}
