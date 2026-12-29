package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.CreditCalculationService.Credit;
import com.finguard.organization.GstStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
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

/** Permanent once issued. Voiding it is the only change, and the database refuses any other. */
@Entity
@Table(name = "credit_notes")
class CreditNote {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID customerId;
    private UUID invoiceId;
    private LocalDate creditDate;
    private int financialYear;
    private int sequenceNumber;
    private String creditNoteNumber;
    private String reason;

    // Copies from the invoice, which has copies of the business and the customer itself.
    private String invoiceNumber;
    private LocalDate invoiceDate;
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

    private BigDecimal taxableTotal;
    private BigDecimal taxTotal;
    private BigDecimal roundOffAmount;
    private BigDecimal total;
    private UUID idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;

    private UUID issuedBy;
    private Instant issuedAt;
    private Instant voidedAt;
    private UUID voidedBy;
    private String voidReason;

    @OneToMany(mappedBy = "creditNote", cascade = CascadeType.PERSIST)
    @OrderBy("position")
    private List<CreditNoteLine> lines = new ArrayList<>();

    /** Always one. A list, because JPA would load a single one with every credit note. */
    @OneToMany(mappedBy = "creditNote", cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
    private List<SettlementAdjustment> adjustments = new ArrayList<>();

    protected CreditNote() {
        // Required by JPA.
    }

    CreditNote(UUID organizationId, UUID userId, Invoice invoice, CreditNoteDetails details, Credit credit,
            InvoiceNumber number, UUID idempotencyKey, String requestHash, Instant now) {
        this.organizationId = organizationId;
        customerId = invoice.getCustomerId();
        invoiceId = invoice.getId();
        creditDate = details.creditDate();
        financialYear = number.financialYear();
        sequenceNumber = number.sequence();
        creditNoteNumber = number.text();
        reason = details.reason();
        invoiceNumber = invoice.getInvoiceNumber();
        invoiceDate = invoice.getInvoiceDate();
        sellerLegalName = invoice.getSellerLegalName();
        sellerAddress = invoice.getSellerAddress();
        sellerStateCode = invoice.getSellerStateCode();
        sellerGstStatus = invoice.getSellerGstStatus();
        sellerGstin = invoice.getSellerGstin();
        customerName = invoice.getCustomerName();
        customerAddress = invoice.getCustomerAddress();
        customerStateCode = invoice.getCustomerStateCode();
        customerGstin = invoice.getCustomerGstin();
        taxableTotal = credit.taxable();
        taxTotal = credit.tax();
        roundOffAmount = credit.roundOff();
        total = credit.total();
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        issuedBy = userId;
        issuedAt = now;
        credit.lines().forEach(line -> lines.add(new CreditNoteLine(this, organizationId, invoiceId, line)));
        adjustments.add(new SettlementAdjustment(this, organizationId, customerId, invoiceId, total));
    }

    /** As recorded in the audit log. */
    Map<String, Object> values() {
        var values = new LinkedHashMap<String, Object>();
        values.put("creditNoteNumber", creditNoteNumber);
        values.put("invoiceNumber", invoiceNumber);
        values.put("customerName", customerName);
        values.put("creditReason", reason);
        values.put("total", total.toString());
        return values;
    }

    UUID getId() {
        return id;
    }

    UUID getInvoiceId() {
        return invoiceId;
    }

    LocalDate getCreditDate() {
        return creditDate;
    }

    String getCreditNoteNumber() {
        return creditNoteNumber;
    }

    String getReason() {
        return reason;
    }

    String getInvoiceNumber() {
        return invoiceNumber;
    }

    LocalDate getInvoiceDate() {
        return invoiceDate;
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

    BigDecimal getRoundOffAmount() {
        return roundOffAmount;
    }

    BigDecimal getTotal() {
        return total;
    }

    String getRequestHash() {
        return requestHash;
    }

    Instant getIssuedAt() {
        return issuedAt;
    }

    Instant getVoidedAt() {
        return voidedAt;
    }

    String getVoidReason() {
        return voidReason;
    }

    List<CreditNoteLine> getLines() {
        return lines;
    }
}
