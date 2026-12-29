package com.finguard.imports;

import com.finguard.imports.ImportRow.Status;
import java.util.List;

/** What an import would do. Nothing is saved yet. */
public record ImportCheck(List<ImportRow> rows, int ready, int duplicates, int wrong) {

    public static ImportCheck of(List<ImportRow> rows) {
        return new ImportCheck(rows, count(rows, Status.READY), count(rows, Status.DUPLICATE),
                count(rows, Status.WRONG));
    }

    private static int count(List<ImportRow> rows, Status status) {
        return (int) rows.stream().filter(row -> row.status() == status).count();
    }
}
