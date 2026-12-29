package com.finguard.imports;

import com.finguard.imports.ImportRow.ImportProblem;
import com.finguard.imports.ImportRow.Status;
import com.finguard.imports.RowImporter.Checked;
import com.finguard.shared.ApiException;
import jakarta.validation.Validator;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Collects what is wrong with one row, with at most one problem for each column. */
public final class RowCheck {

    private static final Pattern ISO_DATE = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");
    /** Spreadsheets in India write dates with either separator. The day is always first. */
    private static final Pattern INDIAN_DATE = Pattern.compile("(\\d{1,2})([/-])(\\d{1,2})\\2(\\d{4})");
    private static final int MAX_SHOWN = 200;

    private final CsvRow row;
    private final Validator validator;
    private final Map<String, ImportProblem> problems = new LinkedHashMap<>();

    public RowCheck(CsvRow row, Validator validator) {
        this.row = row;
        this.validator = validator;
    }

    public void problem(String column, String message) {
        var value = row.cell(column);
        problems.putIfAbsent(column, new ImportProblem(column, value == null ? null : shorten(value), message));
    }

    public @Nullable LocalDate date(String column) {
        var text = row.cell(column);
        if (text == null) {
            return null;
        }
        try {
            var iso = ISO_DATE.matcher(text);
            if (iso.matches()) {
                return date(iso.group(1), iso.group(2), iso.group(3));
            }
            var indian = INDIAN_DATE.matcher(text);
            if (indian.matches()) {
                return date(indian.group(4), indian.group(3), indian.group(1));
            }
        } catch (DateTimeException e) {
            // Such as 31 February: reported below.
        }
        problem(column, "Write the date as 2026-12-31 or 31/12/2026, with the day before the month.");
        return null;
    }

    private static LocalDate date(String year, String month, String day) {
        return LocalDate.of(Integer.parseInt(year), Integer.parseInt(month), Integer.parseInt(day));
    }

    /**
     * Applies the rules of the normal form. {@code columns} has the column of each form field. {@code rules} only runs
     * if everything is filled in correctly so far.
     */
    public void validate(Object details, Map<String, String> columns, Runnable rules) {
        for (var violation : validator.validate(details)) {
            var field = violation.getPropertyPath().toString();
            problem(columns.getOrDefault(field, field), violation.getMessage());
        }
        if (!problems.isEmpty()) {
            return;
        }
        try {
            rules.run();
        } catch (ApiException e) {
            e.fieldErrors().forEach((field, message) -> problem(columns.getOrDefault(field, field), message));
            if (problems.isEmpty()) {
                throw e;
            }
        }
    }

    public boolean hasProblems() {
        return !problems.isEmpty();
    }

    /** {@code titleColumn} is what people recognise the row by. */
    public <T> Checked<T> result(String titleColumn, @Nullable String amount, @Nullable LocalDate date,
            List<String> texts, @Nullable String duplicate, T details) {
        var status = hasProblems() ? Status.WRONG : duplicate != null ? Status.DUPLICATE : Status.READY;
        var title = row.cell(titleColumn);
        return new Checked<>(new ImportRow(row.number(), status, title == null ? "" : shorten(title), amount, date,
                texts, status == Status.DUPLICATE ? duplicate : null, List.copyOf(problems.values())),
                hasProblems() ? null : details);
    }

    private static String shorten(String text) {
        return text.length() <= MAX_SHOWN ? text : text.substring(0, MAX_SHOWN) + "…";
    }
}
