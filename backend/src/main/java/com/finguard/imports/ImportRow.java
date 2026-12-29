package com.finguard.imports;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A row as shown before importing. {@code duplicate} says what it looks like, and {@code details} are short texts. */
public record ImportRow(int row, Status status, String title, @Nullable String amount, @Nullable LocalDate date,
        List<String> details, @Nullable String duplicate, List<ImportProblem> problems) {

    public enum Status {
        READY, DUPLICATE, WRONG
    }

    public record ImportProblem(String column, @Nullable String value, String message) {
    }
}
