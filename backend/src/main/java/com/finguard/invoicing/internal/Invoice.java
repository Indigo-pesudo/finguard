package com.finguard.invoicing.internal;

import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.invoicing.internal.InvoiceCalculationService.CalculatedLine;
import com.finguard.invoicing.internal.InvoiceCalculationService.Totals;
import com.finguard.organization.BusinessProfiles.BusinessProfile;
import com.finguard.organization.GstStatus;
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

    // Filled in when issuing, and never changed afterwards. These are copies, so later changes to the
    // business or the customer do not alter the invoice.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private DocumentType documentType;

    private Integer financialYear;
    private Integer sequenceNumber;
    private String invoiceNumber;
    private Instant issuedAt;
    private Boolean roundOffEnabled;
    private String sellerLegalName;
    private String sellerAddress;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String sellerStateCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private GstStatus sellerGstStatus;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String sellerGstin;

    private String customerName;
    private String customerAddress;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String customerStateCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String customerGstin;

    private Instant voidedAt;
    private String voidReason;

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

    /** The saved draft as the user entered it, to check and calculate it again. */
    InvoiceDetails details() {
        return new InvoiceDetails(customerId, invoiceDate, dueDate, placeOfSupply,
                lines.stream().map(InvoiceLine::details).toList());
    }

    /** Also compares the taxes of each line, because IGST can replace CGST and SGST with the same total. */
    boolean hasSameAmounts(Content content) {
        var saved = InvoiceResponse.from(this, "", null);
        var fresh = InvoiceResponse.from(new Invoice(organizationId, content, updatedAt), "", null);
        return saved.lines().equals(fresh.lines()) && supplyType == content.supplyType()
                && saved.roundOffAmount().equals(fresh.roundOffAmount()) && saved.total().equals(fresh.total());
    }

    void issue(InvoiceNumber number, DocumentType type, BusinessProfile seller, ContactSummary customer,
            Instant now) {
        status = InvoiceStatus.ISSUED;
        documentType = type;
        financialYear = number.financialYear();
        sequenceNumber = number.sequence();
        invoiceNumber = number.text();
        issuedAt = now;
        updatedAt = now;
        roundOffEnabled = seller.roundOffEnabled();
        sellerLegalName = seller.legalName();
        sellerAddress = seller.address();
        sellerStateCode = seller.stateCode();
        sellerGstStatus = seller.gstStatus();
        sellerGstin = seller.gstin();
        customerName = customer.name();
        customerAddress = customer.address();
        customerStateCode = customer.stateCode();
        customerGstin = customer.gstin();
    }

    void voidIt(String reason, Instant now) {
        status = InvoiceStatus.VOID;
        voidReason = reason;
        voidedAt = now;
        updatedAt = now;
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

    BigDecimal getRoundOffAmount() {
        return roundOffAmount;
    }

    BigDecimal getTotal() {
        return total;
    }

    DocumentType getDocumentType() {
        return documentType;
    }

    String getInvoiceNumber() {
        return invoiceNumber;
    }

    Instant getIssuedAt() {
        return issuedAt;
    }

    String getSellerLegalName() {
        return sellerLegalName;
    }

    String getSellerAddress() {
        return sellerAddress;
    }

    String getSellerStateCode() {
        return sellerStateCode;
    }

    GstStatus getSellerGstStatus() {
        return sellerGstStatus;
    }

    String getSellerGstin() {
        return sellerGstin;
    }

    String getCustomerName() {
        return customerName;
    }

    String getCustomerAddress() {
        return customerAddress;
    }

    String getCustomerStateCode() {
        return customerStateCode;
    }

    String getCustomerGstin() {
        return customerGstin;
    }

    Instant getVoidedAt() {
        return voidedAt;
    }

    String getVoidReason() {
        return voidReason;
    }

    long getVersion() {
        return version;
    }

    List<InvoiceLine> getLines() {
        return lines;
    }
}
