package com.finguard.invoicing.internal;

import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Money is text, because JSON numbers become floating point in the browser. */
record InvoiceResponse(UUID id, InvoiceStatus status, UUID customerId, String customerName, LocalDate invoiceDate,
        LocalDate dueDate, String placeOfSupply, @Nullable SupplyType supplyType, List<InvoiceLineResponse> lines,
        String grossTotal, String discountTotal, String taxableTotal, List<TaxTotal> taxTotals, String roundOffAmount,
        String total, long version) {

    record InvoiceLineResponse(String description, @Nullable String hsnSac, String quantity, @Nullable String unit,
            String unitPrice, String gross, @Nullable DiscountType discountType, @Nullable String discountValue,
            String discountAmount, String taxableAmount, @Nullable UUID taxRateId, @Nullable String taxRateName,
            @Nullable TaxTreatment taxTreatment, List<LineTax> taxes, String total) {
    }

    record LineTax(TaxType taxType, String percentage, String amount) {
    }

    /** All tax of one type on the invoice. */
    record TaxTotal(TaxType taxType, String amount) {
    }

    record InvoiceSummary(UUID id, InvoiceStatus status, String customerName, LocalDate invoiceDate,
            LocalDate dueDate, String total) {
    }

    record InvoicePage(List<InvoiceSummary> invoices, boolean hasMore) {
    }

    static InvoiceResponse from(Invoice i, String customerName) {
        var taxTotals = new TreeMap<TaxType, BigDecimal>();
        i.getLines().forEach(line -> line.getTaxes().forEach(
                tax -> taxTotals.merge(tax.taxType(), tax.taxAmount(), BigDecimal::add)));
        return new InvoiceResponse(i.getId(), i.getStatus(), i.getCustomerId(), customerName, i.getInvoiceDate(),
                i.getDueDate(), i.getPlaceOfSupply(), i.getSupplyType(),
                i.getLines().stream().map(InvoiceResponse::line).toList(),
                i.getGrossTotal().toString(), i.getDiscountTotal().toString(), i.getTaxableTotal().toString(),
                taxTotals.entrySet().stream().map(t -> new TaxTotal(t.getKey(), t.getValue().toString())).toList(),
                i.getRoundOffAmount().toString(), i.getTotal().toString(), i.getVersion());
    }

    static InvoiceSummary summary(Invoice i, String customerName) {
        return new InvoiceSummary(i.getId(), i.getStatus(), customerName, i.getInvoiceDate(), i.getDueDate(),
                i.getTotal().toString());
    }

    private static InvoiceLineResponse line(InvoiceLine l) {
        return new InvoiceLineResponse(l.getDescription(), l.getHsnSac(), Money.withoutTrailingZeros(l.getQuantity()),
                l.getUnit(), Money.withoutTrailingZeros(l.getUnitPrice()), l.getGross().toString(),
                l.getDiscountType(),
                l.getDiscountValue() == null ? null : Money.withoutTrailingZeros(l.getDiscountValue()),
                l.getDiscountAmount().toString(), l.getTaxableAmount().toString(), l.getTaxRateId(),
                l.getTaxRateName(), l.getTaxTreatment(),
                l.getTaxes().stream().map(t -> new LineTax(t.taxType(), Money.withoutTrailingZeros(t.percentage()),
                        t.taxAmount().toString())).toList(),
                l.getTotal().toString());
    }
}
