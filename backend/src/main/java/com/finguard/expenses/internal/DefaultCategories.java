package com.finguard.expenses.internal;

import com.finguard.organization.OrganizationCreated;
import java.time.Clock;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Every business starts with these. They are part of creating it, so they have no audit events of their own. */
@Component
class DefaultCategories {

    static final List<String> NAMES = List.of("Bank charges", "Marketing", "Office supplies", "Other",
            "Professional fees", "Rent", "Repairs and maintenance", "Salaries", "Stock and materials",
            "Transport and delivery", "Travel", "Utilities");

    private final ExpenseCategoryRepository categories;
    private final Clock clock;

    DefaultCategories(ExpenseCategoryRepository categories, Clock clock) {
        this.categories = categories;
        this.clock = clock;
    }

    /** Runs before the business is committed: they are saved together or not at all. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(OrganizationCreated event) {
        NAMES.forEach(name -> categories.saveAndFlush(
                new ExpenseCategory(event.organizationId(), name, clock.instant())));
    }
}
