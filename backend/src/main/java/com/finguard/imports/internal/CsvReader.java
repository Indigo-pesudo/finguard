package com.finguard.imports.internal;

import com.finguard.imports.CsvColumn;
import com.finguard.imports.CsvRow;
import com.finguard.shared.ApiException;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.jspecify.annotations.Nullable;

/** Turns an untrusted file into rows, or explains what is wrong with the file as a whole. */
final class CsvReader {

    static final int MAX_ROWS = 1_000;

    /** Excel starts UTF-8 files with it, and needs it to recognise them. */
    static final char FILE_MARKER = '\uFEFF';

    private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder().setIgnoreEmptyLines(false).get();

    private CsvReader() {
    }

    static List<CsvRow> read(byte[] file, List<CsvColumn> columns) {
        var text = decode(file);
        // Counted here, because the parser does not say where it failed.
        int number = 0;
        try (var parser = CSVParser.parse(new StringReader(text), FORMAT)) {
            var records = parser.iterator();
            if (!records.hasNext()) {
                throw wrong("The file is empty.");
            }
            number = 1;
            var headings = headings(records.next(), columns);
            var rows = new ArrayList<CsvRow>();
            while (records.hasNext()) {
                number++;
                var row = row(number, records.next(), headings);
                // Spreadsheets often leave empty rows at the end.
                if (row.cells().isEmpty()) {
                    continue;
                }
                if (rows.size() == MAX_ROWS) {
                    throw wrong("The file has more than 1,000 rows. Split it into smaller files.");
                }
                rows.add(row);
            }
            if (rows.isEmpty()) {
                throw wrong("The file has headings but no rows.");
            }
            return rows;
        } catch (IOException | UncheckedIOException e) {
            throw wrong("The file cannot be read after row " + number + ". Check the quotation marks there.");
        }
    }

    private static String decode(byte[] file) {
        try {
            var text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
            // PostgreSQL cannot store this character. It usually means that the file is not a text file.
            if (text.indexOf('\0') < 0) {
                return !text.isEmpty() && text.charAt(0) == FILE_MARKER ? text.substring(1) : text;
            }
        } catch (CharacterCodingException e) {
            // Reported below.
        }
        throw wrong("This is not a CSV file in UTF-8. In Excel, save it as “CSV UTF-8 (Comma delimited)”.");
    }

    /** The column of each position. Null for an empty heading. */
    private static List<@Nullable String> headings(CSVRecord record, List<CsvColumn> columns) {
        var found = new ArrayList<@Nullable String>();
        for (var cell : record) {
            if (cell.isBlank()) {
                found.add(null);
                continue;
            }
            var column = columns.stream().filter(c -> CsvRow.key(c.name()).equals(CsvRow.key(cell))).findFirst()
                    .orElseThrow(() -> wrong("The column “" + (cell.length() > 50 ? cell.substring(0, 50) + "…" : cell)
                            + "” is not known. Use the headings of the template: " + names(columns) + "."));
            if (found.contains(column.name())) {
                throw wrong("The column “" + column.name() + "” appears twice.");
            }
            found.add(column.name());
        }
        var missing = columns.stream().filter(c -> c.required() && !found.contains(c.name())).toList();
        if (!missing.isEmpty()) {
            throw wrong("The first row must have the headings. Missing: " + names(missing) + ".");
        }
        return found;
    }

    private static CsvRow row(int number, CSVRecord record, List<@Nullable String> headings) {
        var cells = new LinkedHashMap<String, String>();
        for (int i = 0; i < record.size(); i++) {
            if (record.get(i).isBlank()) {
                continue;
            }
            var column = i < headings.size() ? headings.get(i) : null;
            if (column == null) {
                throw wrong("Row " + number + " has a value without a heading. If a text contains a comma, "
                        + "put it in quotation marks.");
            }
            cells.put(column, record.get(i).strip());
        }
        return new CsvRow(number, cells);
    }

    private static String names(List<CsvColumn> columns) {
        return columns.stream().map(CsvColumn::name).collect(Collectors.joining(", "));
    }

    private static ApiException wrong(String message) {
        return ApiException.invalidField("file", message);
    }
}
