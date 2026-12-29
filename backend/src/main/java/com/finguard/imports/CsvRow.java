package com.finguard.imports;

import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * {@code number} is the row that a spreadsheet shows, where the headings are row 1. {@code cells} has the filled cells
 * by the name of their column.
 */
public record CsvRow(int number, Map<String, String> cells) {

    public @Nullable String cell(String column) {
        return cells.get(column);
    }

    /** For comparing names as people do: "ravi  stores" is "Ravi Stores". */
    public static String key(String name) {
        return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
