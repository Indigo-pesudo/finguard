package com.finguard.invoicing.internal;

import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * Calculates credit notes from the taxes saved on the invoice, not from today's rates. It does not use the database.
 *
 * <p>Rounding each credit by itself could leave a paisa behind. So the credit that uses up a line takes exactly the
 * tax that is left on it, and the one that uses up the whole invoice also takes its round-off.
 */
@Service
class CreditCalculationService {

    record CreditTax(TaxType type, BigDecimal percentage, BigDecimal amount) {
    }

    /** A part of an invoice line, or all of it. */
    record CreditLine(InvoiceLine line, BigDecimal taxable, List<CreditTax> taxes) {

        BigDecimal tax() {
            return sum(taxes, CreditTax::amount);
        }
    }

    record Credit(List<CreditLine> lines, BigDecimal roundOff) {

        BigDecimal taxable() {
            return sum(lines, CreditLine::taxable);
        }

        BigDecimal tax() {
            return sum(lines, CreditLine::tax);
        }

        BigDecimal total() {
            return taxable().add(tax()).add(roundOff);
        }
    }

    /** What the active credit notes have left of the invoice, without lines that are used up. */
    Credit remaining(Invoice invoice, Collection<CreditNote> active) {
        var lines = invoice.getLines().stream().map(line -> {
            var credited = active.stream().flatMap(note -> note.getLines().stream())
                    .filter(credit -> credit.getInvoiceLineId().equals(line.getId())).toList();
            var taxes = line.getTaxes().stream().map(tax -> new CreditTax(tax.taxType(), tax.percentage(),
                    tax.taxAmount().subtract(sum(credited, credit -> credit.taxOf(tax.taxType()))))).toList();
            return new CreditLine(line, line.getTaxableAmount().subtract(sum(credited, CreditNoteLine::getTaxableAmount)),
                    taxes);
        }).filter(line -> line.taxable().signum() > 0).toList();
        return new Credit(lines, invoice.getRoundOffAmount().subtract(sum(active, CreditNote::getRoundOffAmount)));
    }

    /** {@code amounts} are before tax, by position on the invoice. None may be more than what remains. */
    Credit credit(Credit remaining, Map<Integer, BigDecimal> amounts) {
        var left = new LinkedHashMap<Integer, CreditLine>();
        remaining.lines().forEach(line -> left.put(line.line().getPosition(), line));
        var lines = left.entrySet().stream().filter(entry -> amounts.containsKey(entry.getKey()))
                .map(entry -> part(entry.getValue(), amounts.get(entry.getKey()))).toList();
        var usesUpTheInvoice = lines.equals(remaining.lines());
        return new Credit(lines, usesUpTheInvoice ? remaining.roundOff() : Money.ZERO);
    }

    private static CreditLine part(CreditLine left, BigDecimal amount) {
        if (amount.compareTo(left.taxable()) == 0) {
            return left;
        }
        return new CreditLine(left.line(), amount, left.taxes().stream().map(tax -> new CreditTax(tax.type(),
                tax.percentage(), Money.percentageOf(amount, tax.percentage()).min(tax.amount()))).toList());
    }

    static <T> BigDecimal sum(Collection<T> items, Function<T, BigDecimal> amount) {
        return items.stream().map(amount).reduce(Money.ZERO, BigDecimal::add);
    }
}
