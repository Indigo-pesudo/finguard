package com.finguard.expenses.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

/** Never renamed, so old expenses keep their meaning. */
@Entity
@Table(name = "expense_categories")
class ExpenseCategory {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private String name;
    private Instant archivedAt;
    private Instant createdAt;

    protected ExpenseCategory() {
        // Required by JPA.
    }

    ExpenseCategory(UUID organizationId, String name, Instant createdAt) {
        this.organizationId = organizationId;
        this.name = name;
        this.createdAt = createdAt;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    boolean isArchived() {
        return archivedAt != null;
    }

    /** Null restores it. */
    void setArchivedAt(@Nullable Instant archivedAt) {
        this.archivedAt = archivedAt;
    }
}
