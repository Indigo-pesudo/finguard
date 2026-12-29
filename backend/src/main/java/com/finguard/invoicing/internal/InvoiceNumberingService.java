package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives out invoice and credit note numbers without gaps or duplicates. */
@Service
class InvoiceNumberingService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

    /** Two separate counters. The texts are constants, so they are safe inside SQL. */
    enum Series {
        INVOICE("invoice_sequences", "last_invoice_date", "invoiceDate", "The latest issued invoice"),
        CREDIT_NOTE("credit_note_sequences", "last_credit_date", "creditDate", "The latest credit note");

        private final String table;
        private final String dateColumn;
        private final String field;
        private final String latest;

        Series(String table, String dateColumn, String field, String latest) {
            this.table = table;
            this.dateColumn = dateColumn;
            this.field = field;
            this.latest = latest;
        }
    }

    /** The first one that the business does not use for invoices, because no two documents may share a number. */
    private static final List<String> CREDIT_NOTE_PREFIXES = List.of("CN", "CRN", "CDN");

    private record Counter(int lastNumber, LocalDate lastDate) {
    }

    private final JdbcTemplate jdbc;

    InvoiceNumberingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Uses the caller's transaction. The counter stays locked until it ends, so others issuing in the
     * same business wait, and a failure also takes the number back.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public InvoiceNumber next(Series series, UUID organizationId, String prefix, LocalDate date) {
        var year = InvoiceNumber.financialYear(date);
        if (series == Series.INVOICE && usedByCreditNotes(organizationId, prefix, year)) {
            throw new ApiException(HttpStatus.CONFLICT, "PREFIX_USED_BY_CREDIT_NOTES", "Credit notes of this year already "
                    + "start with " + prefix + ". Choose another invoice prefix under Details.");
        }
        jdbc.update("""
                INSERT INTO %s (organization_id, financial_year, last_number, %s)
                VALUES (?, ?, 0, ?) ON CONFLICT DO NOTHING""".formatted(series.table, series.dateColumn),
                organizationId, year, date);
        var counter = jdbc.queryForObject("""
                SELECT last_number, %s FROM %s
                WHERE organization_id = ? AND financial_year = ? FOR UPDATE""".formatted(series.dateColumn, series.table),
                (row, n) -> new Counter(row.getInt(1), row.getObject(2, LocalDate.class)), organizationId, year);
        if (date.isBefore(counter.lastDate())) {
            throw ApiException.invalidField(series.field, series.latest + " is dated "
                    + DATE.format(counter.lastDate()) + ". Use that date or a later one.");
        }
        if (counter.lastNumber() >= InvoiceNumber.LAST_SEQUENCE) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_NUMBERS_LEFT",
                    "This business has used all numbers of this financial year.");
        }
        var number = InvoiceNumber.of(prefix, year, counter.lastNumber() + 1);
        jdbc.update("""
                UPDATE %s SET last_number = ?, %s = ?
                WHERE organization_id = ? AND financial_year = ?""".formatted(series.table, series.dateColumn),
                number.sequence(), date, organizationId, year);
        return number;
    }

    public String creditNotePrefix(UUID organizationId, String invoicePrefix, LocalDate date) {
        var used = jdbc.queryForList("""
                SELECT DISTINCT split_part(invoice_number, '/', 1) FROM invoices
                WHERE organization_id = ? AND financial_year = ?""", String.class, organizationId,
                InvoiceNumber.financialYear(date));
        return CREDIT_NOTE_PREFIXES.stream().filter(prefix -> !prefix.equals(invoicePrefix) && !used.contains(prefix))
                .findFirst().orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_NUMBERS_LEFT",
                        "This year's invoices use every prefix for credit notes: CN, CRN and CDN."));
    }

    private boolean usedByCreditNotes(UUID organizationId, String prefix, int year) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM credit_notes WHERE organization_id = ? AND financial_year = ?
                    AND split_part(credit_note_number, '/', 1) = ?)""", Boolean.class, organizationId, year, prefix));
    }
}
