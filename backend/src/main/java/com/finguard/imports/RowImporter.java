package com.finguard.imports;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What a module adds to import its own records. {@code T} is what its normal form sends. */
public interface RowImporter<T> {

    Kind kind();

    List<CsvColumn> columns();

    /** One answer for each row, in the same order. Saves nothing. */
    List<Checked<T>> check(UUID organizationId, List<CsvRow> rows);

    /** Follows the same rules as the normal form, inside the transaction of the import. */
    void save(UUID organizationId, UUID userId, T details);

    enum Kind {
        CONTACTS, EXPENSES
    }

    /** {@code details} is null if the row is wrong. */
    record Checked<T>(ImportRow row, @Nullable T details) {
    }
}
