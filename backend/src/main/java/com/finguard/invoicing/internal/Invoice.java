package com.finguard.invoicing.internal;

import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.InvoiceCalculationService.CalculatedLine;
import com.finguard.invoicing.internal.InvoiceCalculationService.Totals;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "invoices")
class Invoice {

    /** Checked details with their calculated amounts, ready to save. */
    record Content(InvoiceDetails details, ContactSummary customer, @Nullable SupplyType supplyType,
            List<ContentLine> lines, Totals totals) {
    }

    record ContentLine(InvoiceDetails.Line details, @Nullable TaxRate rate, CalculatedLine calculated) {
    }

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private InvoiceStatus status;

    private LocalDate invoiceDate;
    private LocalDate dueDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String placeOfSupply;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private SupplyType supplyType;

    private BigDecimal grossTotal;
    private BigDecimal discountTotal;
    private BigDecimal taxableTotal;
    private BigDecimal taxTotal;
    private BigDecimal roundOffAmount;
    private BigDecimal total;

    @Version
    private long version;

    private Instant createdAt;
    private Instant updatedAt;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<InvoiceLine> lines = new ArrayList<>();

    protected Invoice() {
        // Required by JPA.
    }

    Invoice(UUID organizationId, Content content, Instant now) {
        this.organizationId = organizationId;
        this.status = InvoiceStatus.DRAFT;
        this.createdAt = now;
        replaceContent(content, now);
    }

    void replaceContent(Content content, Instant now) {
        // Changing this column also raises the version when only the lines are different.
        updatedAt = now;
        customerId = content.customer().id();
        invoiceDate = content.details().invoiceDate();
        dueDate = content.details().dueDate();
        placeOfSupply = content.details().placeOfSupply();
        supplyType = content.supplyType();
        grossTotal = content.totals().gross();
        discountTotal = content.totals().discount();
        taxableTotal = content.totals().taxable();
        taxTotal = content.totals().tax();
        roundOffAmount = content.totals().roundOff();
        total = content.totals().total();
        lines.clear();
        for (var line : content.lines()) {
            lines.add(new InvoiceLine(this, organizationId, lines.size() + 1, line.details(), line.rate(),
                    line.calculated()));
        }
    }

    /** As recorded in the audit log. */
    Map<String, Object> values(String customerName) {
        var values = new LinkedHashMap<String, Object>();
        values.put("customerName", customerName);
        values.put("invoiceDate", invoiceDate.toString());
        values.put("dueDate", dueDate.toString());
        values.put("placeOfSupply", placeOfSupply);
        values.put("lines", String.join("\n", lines.stream().map(InvoiceLine::summary).toList()));
        values.put("roundOffAmount", roundOffAmount.toString());
        values.put("total", total.toString());
        return values;
    }

    UUID getId() {
        return id;
    }

    UUID getCustomerId() {
        return customerId;
    }

    InvoiceStatus getStatus() {
        return status;
    }

    LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    LocalDate getDueDate() {
        return dueDate;
    }

    String getPlaceOfSupply() {
        return placeOfSupply;
    }

    SupplyType getSupplyType() {
        return supplyType;
    }

    BigDecimal getGrossTotal() {
        return grossTotal;
    }

    BigDecimal getDiscountTotal() {
        return discountTotal;
    }

    BigDecimal getTaxableTotal() {
        return taxableTotal;
    }

    BigDecimal getRoundOffAmount() {
        return roundOffAmount;
    }

    BigDecimal getTotal() {
        return total;
    }

    long getVersion() {
        return version;
    }

    List<InvoiceLine> getLines() {
        return lines;
    }
}
