package com.finguard.imports.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.finguard.imports.CsvColumn;
import com.finguard.imports.CsvRow;
import com.finguard.shared.ApiException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CsvReaderTest {

    private static final List<CsvColumn> COLUMNS = List.of(new CsvColumn("Name", true), new CsvColumn("Amount", true),
            new CsvColumn("Paid on", false));

    @Test
    void readsQuotesCommasLineBreaksAndHindi() {
        var rows = read("Name,Amount\r\n\"Shah, Mehta \"\"and\"\" Sons\",1\r\n\"Line 1\nLine 2\",2\r\nरवि स्टोर्स,3");
        assertThat(rows).containsExactly(new CsvRow(2, Map.of("Name", "Shah, Mehta \"and\" Sons", "Amount", "1")),
                new CsvRow(3, Map.of("Name", "Line 1\nLine 2", "Amount", "2")),
                new CsvRow(4, Map.of("Name", "रवि स्टोर्स", "Amount", "3")));
    }

    @Test
    void acceptsTheFileMarkerOfExcelAnyLineEndingAndAnyOrderOfHeadings() {
        var expected = List.of(new CsvRow(2, Map.of("Name", "Ravi", "Amount", "5")));
        assertThat(read("\uFEFFName,Amount\nRavi,5\n")).isEqualTo(expected);
        assertThat(read("\uFEFF\"Name\",Amount\rRavi,5\r")).isEqualTo(expected);
        assertThat(read(" amount ,NAME,paid  ON,\r\n 5 , Ravi ,,\r\n")).isEqualTo(expected);
    }

    @Test
    void emptyRowsAreSkippedButStillCount() {
        assertThat(read("Name,Amount\n\nRavi,5\n,\n ,,,\nMeera\n\n")).extracting(CsvRow::number).containsExactly(3, 6);
    }

    @Test
    void allowsExactlyOneThousandRows() {
        assertThat(read("Name,Amount\n" + "a,1\n".repeat(1000) + "\n\n")).hasSize(1000);
        assertThat(problem("Name,Amount\n" + "a,1\n".repeat(1001))).contains("more than 1,000 rows");
    }

    @Test
    void explainsWhatIsWrongWithTheFile() {
        assertThat(problem("")).contains("empty");
        assertThat(problem("Name,Amount\n\n")).contains("no rows");
        assertThat(problem("Ravi,5\nMeera,6")).contains("“Ravi” is not known").contains("Name, Amount, Paid on");
        assertThat(problem("Name,Paid on\nRavi,")).contains("Missing: Amount.");
        assertThat(problem("Name,Amount,name\nRavi,5,Ravi")).contains("“Name” appears twice");
        assertThat(problem("Name;Amount\nRavi;5")).contains("not known");
        // An amount with a comma, or an unquoted address, would move every later value.
        assertThat(problem("Name,Amount\nRavi,5\nMeera,1,200")).startsWith("Row 3 has a value without a heading");
        assertThat(problem("Name,Amount\nRavi,5\n\"Meera,6\nAsha,7")).contains("after row 2").contains("quotation");
        assertThat(problem("Name,Amount\nRavi,5\n\"Meera\"x,6")).contains("after row 2");
        assertThat(problem("Name,Amount\nRa\0vi,5")).contains("UTF-8");
    }

    @Test
    void refusesOtherEncodings() {
        var text = "Name,Amount\nCafé,5";
        for (var charset : List.of(StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16LE, StandardCharsets.UTF_16,
                Charset.forName("windows-1252"))) {
            assertThat(problem(text.getBytes(charset))).as(charset.name()).contains("CSV UTF-8 (Comma delimited)");
        }
    }

    private static List<CsvRow> read(String text) {
        return CsvReader.read(text.getBytes(StandardCharsets.UTF_8), COLUMNS);
    }

    private static String problem(String text) {
        return problem(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String problem(byte[] file) {
        var error = catchThrowableOfType(ApiException.class, () -> CsvReader.read(file, COLUMNS));
        assertThat(error).isNotNull();
        return error.fieldErrors().get("file");
    }
}
