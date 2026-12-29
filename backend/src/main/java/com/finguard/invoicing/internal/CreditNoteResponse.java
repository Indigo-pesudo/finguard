package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.CreditCalculationService.Credit;
import com.finguard.invoicing.internal.InvoiceResponse.LineTax;
import com.finguard.invoicing.internal.InvoiceResponse.Party;
import com.finguard.invoicing.internal.InvoiceResponse.TaxTotal;
import com.finguard.invoicing.internal.InvoiceResponse.VoidDetails;
import com.finguard.organization.GstStatus;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/** Money is text, as in {@link InvoiceResponse}. */
record CreditNoteResponse(UUID id, String creditNoteNumber, LocalDate creditDate, String reason, UUID invoiceId,
        String invoiceNumber, LocalDate invoiceDate, GstStatus sellerGstStatus, Party seller, Party customer,
        CreditAmounts amounts, Instant issuedAt, @Nullable VoidDetails voided) {

    record CreditAmounts(List<CreditedLine> lines, String taxableTotal, String exemptTotal, List<TaxTotal> taxTotals,
            String roundOffAmount, String total) {
    }

    /** {@code lineNumber} counts the lines of the invoice from 1. {@code amount} is before tax. */
    record CreditedLine(int lineNumber, String description, @Nullable String hsnSac, @Nullable String taxRateName,
            @Nullable TaxTreatment taxTreatment, String amount, List<LineTax> taxes, String total) {
    }

    /** What a credit note would come to, and what would then still be owed. */
    record CreditPreview(CreditAmounts amounts, String outstandingAfter) {
    }

    /** {@code everything} is null when nothing is left to credit. */
    record CreditableInvoice(String outstanding, @Nullable CreditAmounts everything) {
    }

    static CreditNoteResponse from(CreditNote c) {
        var lines = c.getLines().stream().map(l -> new CreditedLine(l.getPosition(), l.getDescription(), l.getHsnSac(),
                l.getTaxRateName(), l.getTaxTreatment(), l.getTaxableAmount().toString(),
                l.getTaxes().stream().map(t -> new LineTax(t.taxType(), Money.withoutTrailingZeros(t.percentage()),
                        t.taxAmount().toString())).toList(),
                l.getTotal().toString())).toList();
        return new CreditNoteResponse(c.getId(), c.getCreditNoteNumber(), c.getCreditDate(), c.getReason(),
                c.getInvoiceId(), c.getInvoiceNumber(), c.getInvoiceDate(), c.getSellerGstStatus(),
                new Party(c.getSellerLegalName(), c.getSellerAddress(), c.getSellerStateCode(), c.getSellerGstin()),
                new Party(c.getCustomerName(), c.getCustomerAddress(), c.getCustomerStateCode(),
                        c.getCustomerGstin()),
                amounts(lines, c.getRoundOffAmount(), c.getTotal()), c.getIssuedAt(),
                c.getVoidedAt() == null ? null : new VoidDetails(c.getVoidedAt(), c.getVoidReason()));
    }

    static CreditAmounts amounts(Credit credit) {
        var lines = credit.lines().stream().map(c -> new CreditedLine(c.line().getPosition(),
                c.line().getDescription(), c.line().getHsnSac(), c.line().getTaxRateName(),
                c.line().getTaxTreatment(), c.taxable().toString(),
                c.taxes().stream().map(t -> new LineTax(t.type(), Money.withoutTrailingZeros(t.percentage()),
                        t.amount().toString())).toList(),
                c.taxable().add(c.tax()).toString())).toList();
        return amounts(lines, credit.roundOff(), credit.total());
    }

    private static CreditAmounts amounts(List<CreditedLine> lines, BigDecimal roundOff, BigDecimal total) {
        var taxTotals = new TreeMap<TaxType, BigDecimal>();
        lines.forEach(line -> line.taxes().forEach(
                tax -> taxTotals.merge(tax.taxType(), new BigDecimal(tax.amount()), BigDecimal::add)));
        return new CreditAmounts(lines, total(lines, t -> t == TaxTreatment.TAXABLE),
                total(lines, t -> t != null && t != TaxTreatment.TAXABLE),
                taxTotals.entrySet().stream().map(t -> new TaxTotal(t.getKey(), t.getValue().toString())).toList(),
                roundOff.toString(), total.toString());
    }

    private static String total(List<CreditedLine> lines, Predicate<@Nullable TaxTreatment> treatment) {
        return lines.stream().filter(line -> treatment.test(line.taxTreatment()))
                .map(line -> new BigDecimal(line.amount())).reduce(Money.ZERO, BigDecimal::add).toString();
    }
}
