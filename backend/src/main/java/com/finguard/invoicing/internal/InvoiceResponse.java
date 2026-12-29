package com.finguard.invoicing.internal;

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

/**
 * Money is text, because JSON numbers become floating point in the browser. {@code taxableTotal} and
 * {@code exemptTotal} are after discounts, and both are zero when the business cannot charge GST.
 * {@code totalBeforeTax} is after discounts too, and never zero for that reason.
 */
record InvoiceResponse(UUID id, InvoiceStatus status, UUID customerId, String customerName, LocalDate invoiceDate,
        LocalDate dueDate, String placeOfSupply, @Nullable SupplyType supplyType, List<InvoiceLineResponse> lines,
        String grossTotal, String discountTotal, String totalBeforeTax, String taxableTotal, String exemptTotal, List<TaxTotal> taxTotals,
        String roundOffAmount, String total, @Nullable IssuedDetails issued, @Nullable VoidDetails voided,
        @Nullable Balance balance, long version) {

    /** Only for issued invoices. Nothing is owed on a draft or a void invoice. */
    record Balance(String received, String deducted, String credited, String outstanding, PaymentStatus status, boolean overdue) {
    }

    /** Copies made when issuing. A draft has none. */
    record IssuedDetails(String invoiceNumber, DocumentType documentType, Instant issuedAt, GstStatus sellerGstStatus,
            Party seller, Party customer) {
    }

    record Party(String name, @Nullable String address, String stateCode, @Nullable String gstin) {
    }

    record VoidDetails(Instant voidedAt, String reason) {
    }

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

    record InvoiceSummary(UUID id, InvoiceStatus status, @Nullable String invoiceNumber, String customerName, LocalDate invoiceDate,
            LocalDate dueDate, String totalBeforeTax, String total, @Nullable Balance balance) {
    }

    record InvoicePage(List<InvoiceSummary> invoices, boolean hasMore) {
    }

    static InvoiceResponse from(Invoice i, String customerName, @Nullable Balance balance) {
        var taxTotals = new TreeMap<TaxType, BigDecimal>();
        i.getLines().forEach(line -> line.getTaxes().forEach(
                tax -> taxTotals.merge(tax.taxType(), tax.taxAmount(), BigDecimal::add)));
        return new InvoiceResponse(i.getId(), i.getStatus(), i.getCustomerId(), customerName, i.getInvoiceDate(),
                i.getDueDate(), i.getPlaceOfSupply(), i.getSupplyType(),
                i.getLines().stream().map(InvoiceResponse::line).toList(),
                i.getGrossTotal().toString(), i.getDiscountTotal().toString(), beforeTax(i),
                total(i, t -> t == TaxTreatment.TAXABLE), total(i, t -> t != null && t != TaxTreatment.TAXABLE),
                taxTotals.entrySet().stream().map(t -> new TaxTotal(t.getKey(), t.getValue().toString())).toList(),
                i.getRoundOffAmount().toString(), i.getTotal().toString(), issued(i),
                i.getVoidedAt() == null ? null : new VoidDetails(i.getVoidedAt(), i.getVoidReason()), balance,
                i.getVersion());
    }

    private static String beforeTax(Invoice i) {
        return i.getGrossTotal().subtract(i.getDiscountTotal()).toString();
    }

    private static String total(Invoice i, Predicate<@Nullable TaxTreatment> treatment) {
        return i.getLines().stream().filter(line -> treatment.test(line.getTaxTreatment()))
                .map(InvoiceLine::getTaxableAmount).reduce(Money.ZERO, BigDecimal::add).toString();
    }

    private static @Nullable IssuedDetails issued(Invoice i) {
        return i.getIssuedAt() == null ? null : new IssuedDetails(i.getInvoiceNumber(), i.getDocumentType(),
                i.getIssuedAt(), i.getSellerGstStatus(),
                new Party(i.getSellerLegalName(), i.getSellerAddress(), i.getSellerStateCode(), i.getSellerGstin()),
                new Party(i.getCustomerName(), i.getCustomerAddress(), i.getCustomerStateCode(), i.getCustomerGstin()));
    }

    static InvoiceSummary summary(Invoice i, String customerName, @Nullable Balance balance) {
        return new InvoiceSummary(i.getId(), i.getStatus(), i.getInvoiceNumber(), customerName, i.getInvoiceDate(),
                i.getDueDate(), beforeTax(i), i.getTotal().toString(), balance);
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
