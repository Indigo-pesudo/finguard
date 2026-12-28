package com.finguard.invoicing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.organization.GstStatus;
import java.time.LocalDate;
import java.util.Arrays;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InvoiceNumberTest {

    @ParameterizedTest
    @CsvSource({"2026-03-31, INV, 1, INV/25-26/0001", "2026-04-01, INV, 1, INV/26-27/0001",
            "2027-03-31, A, 9999, A/26-27/9999", "2099-04-01, AB12, 99999, AB12/99-00/99999"})
    void usesTheFinancialYearAndFitsInSixteenCharacters(LocalDate date, String prefix, int sequence, String expected) {
        var number = InvoiceNumber.of(prefix, InvoiceNumber.financialYear(date), sequence);
        assertThat(number.text()).isEqualTo(expected).hasSizeLessThanOrEqualTo(16);
    }

    @ParameterizedTest
    @CsvSource({"REGULAR, TAXABLE, TAX_INVOICE", "REGULAR, TAXABLE TAXABLE, TAX_INVOICE",
            "REGULAR, EXEMPT NIL_RATED, BILL_OF_SUPPLY", "REGULAR, TAXABLE EXEMPT, INVOICE_CUM_BILL_OF_SUPPLY",
            "REGULAR, NIL_RATED TAXABLE, INVOICE_CUM_BILL_OF_SUPPLY", "COMPOSITION, '', BILL_OF_SUPPLY",
            "UNREGISTERED, '', INVOICE"})
    void choosesTheTitle(GstStatus seller, String treatments, DocumentType expected) {
        var list = Arrays.stream(treatments.split(" "))
                .map(t -> t.isEmpty() ? null : TaxTreatment.valueOf(t)).toList();
        assertThat(DocumentType.of(seller, list)).isEqualTo(expected);
    }
}
