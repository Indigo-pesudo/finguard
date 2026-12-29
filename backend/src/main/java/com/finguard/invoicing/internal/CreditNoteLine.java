package com.finguard.invoicing.internal;

import com.finguard.invoicing.internal.CreditCalculationService.CreditLine;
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
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** How much of one invoice line is credited. Never changes after it is saved. */
@Entity
@Immutable
@Table(name = "credit_note_lines")
class CreditNoteLine {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID invoiceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_note_id")
    private CreditNote creditNote;

    private UUID invoiceLineId;
    private int position;
    private String description;
    private String hsnSac;
    private String taxRateName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private TaxTreatment taxTreatment;

    private BigDecimal taxableAmount;
    private BigDecimal taxAmount;
    private BigDecimal total;

    @ElementCollection
    @CollectionTable(name = "credit_note_line_taxes", joinColumns = @JoinColumn(name = "credit_note_line_id"))
    @BatchSize(size = 100)
    private Set<CreditNoteLineTax> taxes = new HashSet<>();

    protected CreditNoteLine() {
        // Required by JPA.
    }

    CreditNoteLine(CreditNote creditNote, UUID organizationId, UUID invoiceId, CreditLine credit) {
        this.creditNote = creditNote;
        this.organizationId = organizationId;
        this.invoiceId = invoiceId;
        invoiceLineId = credit.line().getId();
        position = credit.line().getPosition();
        description = credit.line().getDescription();
        hsnSac = credit.line().getHsnSac();
        taxRateName = credit.line().getTaxRateName();
        taxTreatment = credit.line().getTaxTreatment();
        taxableAmount = credit.taxable();
        taxAmount = credit.tax();
        total = taxableAmount.add(taxAmount);
        credit.taxes().forEach(tax -> taxes.add(
                new CreditNoteLineTax(organizationId, tax.type(), tax.percentage(), tax.amount())));
    }

    BigDecimal taxOf(TaxType type) {
        return taxes.stream().filter(tax -> tax.taxType() == type).map(CreditNoteLineTax::taxAmount)
                .reduce(Money.ZERO, BigDecimal::add);
    }

    /** CGST first, then SGST or UTGST. */
    List<CreditNoteLineTax> getTaxes() {
        return taxes.stream().sorted(Comparator.comparing(CreditNoteLineTax::taxType)).toList();
    }

    UUID getInvoiceLineId() {
        return invoiceLineId;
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

    String getTaxRateName() {
        return taxRateName;
    }

    TaxTreatment getTaxTreatment() {
        return taxTreatment;
    }

    BigDecimal getTaxableAmount() {
        return taxableAmount;
    }

    BigDecimal getTotal() {
        return total;
    }
}
