package com.finguard.imports.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.imports.CsvColumn;
import com.finguard.imports.CsvImports;
import com.finguard.imports.CsvRow;
import com.finguard.imports.ImportCheck;
import com.finguard.imports.ImportResult;
import com.finguard.imports.ImportRow.Status;
import com.finguard.imports.RowImporter;
import com.finguard.imports.RowImporter.Checked;
import com.finguard.shared.ApiException;
import com.finguard.shared.RequestHash;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
class CsvImportService implements CsvImports {

    private final JdbcClient jdbc;
    private final EntityManager entities;
    private final AuditLog audit;
    private final Clock clock;

    CsvImportService(JdbcClient jdbc, EntityManager entities, AuditLog audit, Clock clock) {
        this.jdbc = jdbc;
        this.entities = entities;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<String> template(RowImporter<?> importer) {
        var name = importer.kind().name().toLowerCase(Locale.ROOT) + "-template.csv";
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .body(CsvReader.FILE_MARKER + importer.columns().stream().map(CsvColumn::name)
                        .collect(Collectors.joining(",")) + "\r\n");
    }

    @Override
    @Transactional(readOnly = true)
    public ImportCheck check(UUID organizationId, MultipartFile file, RowImporter<?> importer) {
        return summary(check(organizationId, CsvReader.read(bytes(file), importer.columns()), importer));
    }

    @Override
    @Transactional
    public <T> ImportResult run(UUID organizationId, UUID userId, UUID idempotencyKey, MultipartFile file,
            Collection<Integer> include, int expected, RowImporter<T> importer) {
        var bytes = bytes(file);
        var rows = CsvReader.read(bytes, importer.columns());
        // Imports of one business follow each other, so the second one sees what the first one saved.
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:name, 0))").param("name", "imports " + organizationId)
                .query((row, n) -> true).single();
        var hash = RequestHash.of(importer.kind() + "|" + new TreeSet<>(include) + "|" + expected + "|"
                + HexFormat.of().formatHex(bytes));
        var earlier = earlier(organizationId, idempotencyKey, hash);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        var checked = check(organizationId, rows, importer);
        var summary = summary(checked);
        if (summary.wrong() > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IMPORT_HAS_ERRORS",
                    "Some rows are wrong, so nothing was imported. Check the file again.");
        }
        var chosen = checked.stream().filter(c -> c.row().status() == Status.READY || include.contains(c.row().row()))
                .toList();
        if (chosen.size() != expected) {
            throw new ApiException(HttpStatus.CONFLICT, "IMPORT_CHANGED",
                    "Your records changed since you checked this file, so nothing was imported. Check the file again.");
        }
        if (chosen.isEmpty()) {
            throw ApiException.invalidField("file", "There is nothing to import.");
        }
        for (var c : chosen) {
            importer.save(organizationId, userId, c.details());
            // Otherwise Hibernate compares every record saved so far before each query, which gets slow.
            entities.flush();
            entities.clear();
        }
        var result = new ImportResult(chosen.size(), rows.size() - chosen.size());
        save(organizationId, userId, idempotencyKey, hash, importer.kind(), result);
        return result;
    }

    private static <T> List<Checked<T>> check(UUID organizationId, List<CsvRow> rows, RowImporter<T> importer) {
        return importer.check(organizationId, rows);
    }

    private static ImportCheck summary(List<? extends Checked<?>> checked) {
        return ImportCheck.of(checked.stream().map(Checked::row).toList());
    }

    private Optional<ImportResult> earlier(UUID organizationId, UUID idempotencyKey, String hash) {
        return jdbc.sql("""
                SELECT request_hash, added, left_out FROM imports
                WHERE organization_id = :organizationId AND idempotency_key = :key""")
                .param("organizationId", organizationId).param("key", idempotencyKey)
                .query((row, n) -> {
                    if (!row.getString("request_hash").equals(hash)) {
                        throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_USED",
                                "This import was already sent with a different file. Check the file again.");
                    }
                    return new ImportResult(row.getInt("added"), row.getInt("left_out"));
                }).optional();
    }

    /** Each record also has its own event, as if it had been typed in. */
    private void save(UUID organizationId, UUID userId, UUID idempotencyKey, String hash, RowImporter.Kind kind,
            ImportResult result) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO imports (id, organization_id, kind, idempotency_key, request_hash, added, left_out,
                    imported_by, imported_at)
                VALUES (:id, :organizationId, :kind, :key, :hash, :added, :leftOut, :userId, :now)""")
                .param("id", id).param("organizationId", organizationId).param("kind", kind.name())
                .param("key", idempotencyKey).param("hash", hash).param("added", result.added())
                .param("leftOut", result.leftOut()).param("userId", userId)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC)).update();
        audit.record(organizationId, userId, kind + "_IMPORTED", "IMPORT", id, Change.between(Map.of(),
                Map.of("rowsAdded", result.added(), "rowsLeftOut", result.leftOut())));
    }

    private static byte[] bytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
