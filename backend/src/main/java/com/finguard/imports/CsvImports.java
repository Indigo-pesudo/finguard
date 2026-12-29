package com.finguard.imports;

import java.util.Collection;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

/** The steps that are the same for every kind of record. */
public interface CsvImports {

    /** A file with only the headings. */
    ResponseEntity<String> template(RowImporter<?> importer);

    ImportCheck check(UUID organizationId, MultipartFile file, RowImporter<?> importer);

    /**
     * Saves all rows or none. {@code include} has the row numbers of possible duplicates to import anyway, and
     * {@code expected} is how many rows the user agreed to. Sending the same import again with the same key returns the
     * first result.
     */
    <T> ImportResult run(UUID organizationId, UUID userId, UUID idempotencyKey, MultipartFile file,
            Collection<Integer> include, int expected, RowImporter<T> importer);
}
