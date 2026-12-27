package com.finguard.invoicing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.invoicing.internal.InvoiceCalculationService.CalculatedLine;
import com.finguard.invoicing.internal.TaxCalculationService.Tax;
import com.finguard.shared.IndianState;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Expected values were worked out by hand. They must never be copied from the program's output. */
class CalculationTest {

    private static final String MAHARASHTRA = "27";
    private static final String KARNATAKA = "29";

    private final InvoiceCalculationService calculation = new InvoiceCalculationService();
    private final TaxCalculationService tax = new TaxCalculationService();

    @Test
    void theWorkedExampleFromTheArchitecture() {
        var line = line("3", "333.33", DiscountType.PERCENTAGE, "10", "18", MAHARASHTRA, MAHARASHTRA);

        assertThat(line.amounts().gross()).isEqualTo("999.99");
        assertThat(line.amounts().discount()).isEqualTo("100.00");
        assertThat(line.amounts().taxable()).isEqualTo("899.99");
        assertThat(describe(line)).containsExactly("CGST 9 81.00", "SGST 9 81.00");

        var exact = calculation.totals(List.of(line), false);
        assertThat(exact.total()).isEqualTo("1061.99");
        assertThat(exact.roundOff()).isEqualTo("0.00");
        var rounded = calculation.totals(List.of(line), true);
        assertThat(rounded.total()).isEqualTo("1062.00");
        assertThat(rounded.roundOff()).isEqualTo("0.01");
        assertThat(rounded.taxable()).isEqualTo("899.99");
        assertThat(rounded.tax()).isEqualTo("162.00");
    }

    @Test
    void salesToAnotherStateCarryOneTax() {
        var line = line("3", "333.33", DiscountType.PERCENTAGE, "10", "18", MAHARASHTRA, KARNATAKA);
        // 899.99 × 18% = 161.9982
        assertThat(describe(line)).containsExactly("IGST 18 162.00");
    }

    @Test
    void eachTaxIsRoundedSeparately() {
        // 0.50 × 9% = 0.045, so 0.05 each: 0.10. As one 18% tax it is exactly 0.09.
        assertThat(line("1", "0.50", null, null, "18", MAHARASHTRA, MAHARASHTRA).tax()).isEqualTo("0.10");
        assertThat(line("1", "0.50", null, null, "18", MAHARASHTRA, KARNATAKA).tax()).isEqualTo("0.09");
    }

    @Test
    void totalsAddRoundedLinesInsteadOfTaxingTheSum() {
        var line = line("1", "0.50", null, null, "18", MAHARASHTRA, MAHARASHTRA);
        // Three lines: 3 × 0.10 = 0.30. Taxing the sum of 1.50 would give 0.28.
        var totals = calculation.totals(List.of(line, line, line), false);
        assertThat(totals.taxable()).isEqualTo("1.50");
        assertThat(totals.tax()).isEqualTo("0.30");
        assertThat(totals.total()).isEqualTo("1.80");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            // quantity, unit price, discount type, discount, gross, discount amount, taxable
            "1,     0.005,       null,       null,  0.01,    0.00,   0.01",
            "1,     0.0049,      null,       null,  0.00,    0.00,   0.00",
            "2.5,   10.01,       null,       null,  25.03,   0.00,   25.03",
            "0.001, 1.0000,      null,       null,  0.00,    0.00,   0.00",
            "1,     100,         AMOUNT,     100,   100.00,  100.00, 0.00",
            "1,     100,         AMOUNT,     0.01,  100.00,  0.01,   99.99",
            "1,     100,         PERCENTAGE, 100,   100.00,  100.00, 0.00",
            "1,     0.99,        PERCENTAGE, 50,    0.99,    0.50,   0.49",
            "1,     100,         AMOUNT,     100.01, 100.00, 100.01, -0.01"})
    void roundsHalfUpAtEachStep(String quantity, String price, DiscountType type, String discount, String gross,
            String discountAmount, String taxable) {
        var amounts = calculation.line(new BigDecimal(quantity), new BigDecimal(price), type,
                discount == null ? null : new BigDecimal(discount));
        assertThat(amounts.gross()).isEqualTo(gross);
        assertThat(amounts.discount()).isEqualTo(discountAmount);
        assertThat(amounts.taxable()).isEqualTo(taxable);
    }

    @ParameterizedTest
    @CsvSource({"100.49, -0.49, 100.00", "100.50, 0.50, 101.00", "100.00, 0.00, 100.00", "0.49, -0.49, 0.00"})
    void roundOffGoesToTheNearestRupee(String amount, String roundOff, String total) {
        var line = new CalculatedLine(calculation.line(BigDecimal.ONE, new BigDecimal(amount), null, null), List.of());
        var totals = calculation.totals(List.of(line), true);
        assertThat(totals.roundOff()).isEqualTo(roundOff);
        assertThat(totals.total()).isEqualTo(total);
    }

    @Test
    void aSmallRateIsHalvedExactly() {
        // 0.25% is 0.125% + 0.125%. On 1000.00 that is 1.25 each.
        assertThat(describe(line("1", "1000", null, null, "0.25", MAHARASHTRA, MAHARASHTRA)))
                .containsExactly("CGST 0.125 1.25", "SGST 0.125 1.25");
    }

    @Test
    void onlyUnionTerritoriesWithoutALegislatureUseUtgst() {
        assertThat(Arrays.stream(IndianState.values()).filter(IndianState::usesUtgst).map(IndianState::code))
                .containsExactlyInAnyOrder("04", "26", "31", "35", "38");
        assertThat(describe(line("1", "100", null, null, "18", "04", "04")))
                .containsExactly("CGST 9 9.00", "UTGST 9 9.00");
        assertThat(describe(line("1", "100", null, null, "18", "07", "07")))
                .containsExactly("CGST 9 9.00", "SGST 9 9.00");
        // A sale from a state into a union territory is still between states.
        assertThat(describe(line("1", "100", null, null, "18", "27", "04"))).containsExactly("IGST 18 18.00");
    }

    private CalculatedLine line(String quantity, String price, DiscountType type, String discount, String percentage,
            String sellerState, String placeOfSupply) {
        var rate = new TaxRate(UUID.randomUUID(), "GST", TaxTreatment.TAXABLE, new BigDecimal(percentage),
                LocalDate.EPOCH, null, Instant.EPOCH);
        var amounts = calculation.line(new BigDecimal(quantity), new BigDecimal(price), type,
                discount == null ? null : new BigDecimal(discount));
        return new CalculatedLine(amounts, tax.taxes(rate.getComponents(),
                tax.supplyType(sellerState, placeOfSupply), sellerState, amounts.taxable()));
    }

    private static List<String> describe(CalculatedLine line) {
        return line.taxes().stream().map(CalculationTest::describe).toList();
    }

    private static String describe(Tax tax) {
        return tax.type() + " " + tax.percentage().stripTrailingZeros().toPlainString() + " " + tax.amount();
    }
}
