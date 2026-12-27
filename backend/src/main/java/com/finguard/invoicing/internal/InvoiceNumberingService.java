package com.finguard.invoicing.internal;

import com.finguard.shared.ApiException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives out invoice numbers without gaps or duplicates. */
@Service
class InvoiceNumberingService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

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
    public InvoiceNumber next(UUID organizationId, String prefix, LocalDate invoiceDate) {
        var year = InvoiceNumber.financialYear(invoiceDate);
        jdbc.update("""
                INSERT INTO invoice_sequences (organization_id, financial_year, last_number, last_invoice_date)
                VALUES (?, ?, 0, ?) ON CONFLICT DO NOTHING""", organizationId, year, invoiceDate);
        var counter = jdbc.queryForObject("""
                SELECT last_number, last_invoice_date FROM invoice_sequences
                WHERE organization_id = ? AND financial_year = ? FOR UPDATE""",
                (row, n) -> new Counter(row.getInt(1), row.getObject(2, LocalDate.class)), organizationId, year);
        if (invoiceDate.isBefore(counter.lastDate())) {
            throw ApiException.invalidField("invoiceDate", "The latest issued invoice is dated "
                    + DATE.format(counter.lastDate()) + ". Use that date or a later one.");
        }
        if (counter.lastNumber() >= InvoiceNumber.LAST_SEQUENCE) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_NUMBERS_LEFT",
                    "This business has used all invoice numbers of this financial year.");
        }
        var number = InvoiceNumber.of(prefix, year, counter.lastNumber() + 1);
        jdbc.update("""
                UPDATE invoice_sequences SET last_number = ?, last_invoice_date = ?
                WHERE organization_id = ? AND financial_year = ?""",
                number.sequence(), invoiceDate, organizationId, year);
        return number;
    }
}
