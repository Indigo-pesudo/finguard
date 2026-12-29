package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.InvoiceCalculationService.CalculatedLine;
import com.finguard.shared.Money;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** Saving a draft replaces its lines, so a line itself never changes. */
@Entity
@Table(name = "invoice_lines")
class InvoiceLine {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    private int position;
    private String description;
    private String hsnSac;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal unitPrice;
    private BigDecimal gross;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private DiscountType discountType;

    private BigDecimal discountValue;
    private BigDecimal discountAmount;
    private BigDecimal taxableAmount;
    private UUID taxRateId;
    private String taxRateName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private TaxTreatment taxTreatment;

    private BigDecimal taxAmount;
    private BigDecimal total;

    @ElementCollection
    @CollectionTable(name = "invoice_line_taxes", joinColumns = @JoinColumn(name = "invoice_line_id"))
    @BatchSize(size = 100)
    private Set<InvoiceLineTax> taxes = new HashSet<>();

    protected InvoiceLine() {
        // Required by JPA.
    }

    InvoiceLine(Invoice invoice, UUID organizationId, int position, InvoiceDetails.Line details,
            @Nullable TaxRate rate, CalculatedLine calculated) {
        this.invoice = invoice;
        this.organizationId = organizationId;
        this.position = position;
        description = details.description();
        hsnSac = details.hsnSac();
        quantity = new BigDecimal(details.quantity());
        unit = details.unit();
        unitPrice = new BigDecimal(details.unitPrice());
        gross = calculated.amounts().gross();
        discountType = details.discountType();
        discountValue = details.discountValue() == null ? null : new BigDecimal(details.discountValue());
        discountAmount = calculated.amounts().discount();
        taxableAmount = calculated.amounts().taxable();
        if (rate != null) {
            taxRateId = rate.getId();
            taxRateName = rate.getName();
            taxTreatment = rate.getTreatment();
        }
        taxAmount = calculated.tax();
        total = calculated.total();
        calculated.taxes().forEach(tax -> taxes.add(new InvoiceLineTax(organizationId, tax.type(), tax.percentage(),
                tax.taxableAmount(), tax.amount())));
    }

    InvoiceDetails.Line details() {
        return new InvoiceDetails.Line(description, hsnSac, quantity.toPlainString(), unit, unitPrice.toPlainString(),
                discountType, discountValue == null ? null : discountValue.toPlainString(), taxRateId);
    }

    /** One readable line for the audit log, with everything a user can change. */
    String summary() {
        var text = new StringBuilder(description);
        if (hsnSac != null) {
            text.append(" (HSN/SAC ").append(hsnSac).append(')');
        }
        text.append(": ").append(Money.withoutTrailingZeros(quantity));
        if (unit != null) {
            text.append(' ').append(unit);
        }
        text.append(" × ₹").append(Money.withoutTrailingZeros(unitPrice));
        if (discountType != null) {
            text.append(", discount ").append(discountType == DiscountType.PERCENTAGE
                    ? Money.withoutTrailingZeros(discountValue) + "%" : "₹" + Money.round(discountValue));
        }
        if (taxRateName != null) {
            text.append(", ").append(taxRateName);
        }
        return text.append(" = ₹").append(total).toString();
    }

    /** CGST first, then SGST or UTGST. */
    List<InvoiceLineTax> getTaxes() {
        return taxes.stream().sorted(Comparator.comparing(InvoiceLineTax::taxType)).toList();
    }

    UUID getId() {
        return id;
    }

    int getPosition() {
        return position;
    }

    String getDescription() {
        return description;
    }

    String getHsnSac() {
        return hsnSac;
    }

    BigDecimal getQuantity() {
        return quantity;
    }

    String getUnit() {
        return unit;
    }

    BigDecimal getUnitPrice() {
        return unitPrice;
    }

    BigDecimal getGross() {
        return gross;
    }

    DiscountType getDiscountType() {
        return discountType;
    }

    BigDecimal getDiscountValue() {
        return discountValue;
    }

    BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    BigDecimal getTaxableAmount() {
        return taxableAmount;
    }

    UUID getTaxRateId() {
        return taxRateId;
    }

    String getTaxRateName() {
        return taxRateName;
    }

    TaxTreatment getTaxTreatment() {
        return taxTreatment;
    }

    BigDecimal getTotal() {
        return total;
    }
}
