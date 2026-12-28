package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.TaxCalculationService.Tax;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Calculates line amounts and invoice totals, as in section 8 of the architecture. It does not use the database. */
@Service
class InvoiceCalculationService {

    record LineAmounts(BigDecimal gross, BigDecimal discount, BigDecimal taxable) {
    }

    record CalculatedLine(LineAmounts amounts, List<Tax> taxes) {

        BigDecimal tax() {
            return taxes.stream().map(Tax::amount).reduce(Money.ZERO, BigDecimal::add);
        }

        BigDecimal total() {
            return amounts.taxable().add(tax());
        }
    }

    record Totals(BigDecimal gross, BigDecimal discount, BigDecimal taxable, BigDecimal tax, BigDecimal roundOff,
            BigDecimal total) {
    }

    /** The discount can come out larger than the gross amount. The caller must refuse that. */
    LineAmounts line(BigDecimal quantity, BigDecimal unitPrice, @Nullable DiscountType discountType,
            @Nullable BigDecimal discountValue) {
        var gross = Money.round(quantity.multiply(unitPrice));
        var discount = switch (discountType) {
            case null -> Money.ZERO;
            case AMOUNT -> Money.round(discountValue);
            case PERCENTAGE -> Money.percentageOf(gross, discountValue);
        };
        return new LineAmounts(gross, discount, gross.subtract(discount));
    }

    /** Adds up the rounded line values. Tax is never calculated again from the totals. */
    Totals totals(List<CalculatedLine> lines, boolean roundOffEnabled) {
        var taxable = sum(lines, line -> line.amounts().taxable());
        var tax = sum(lines, CalculatedLine::tax);
        var exact = taxable.add(tax);
        var total = roundOffEnabled ? Money.roundToRupee(exact) : exact;
        return new Totals(sum(lines, line -> line.amounts().gross()), sum(lines, line -> line.amounts().discount()),
                taxable, tax, total.subtract(exact), total);
    }

    private static BigDecimal sum(List<CalculatedLine> lines, Function<CalculatedLine, BigDecimal> amount) {
        return lines.stream().map(amount).reduce(Money.ZERO, BigDecimal::add);
    }
}
