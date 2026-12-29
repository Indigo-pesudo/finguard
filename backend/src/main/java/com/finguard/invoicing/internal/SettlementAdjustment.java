package com.finguard.invoicing.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** Lowers what is owed on an invoice without any cash. The view invoice_balances reads it. */
@Entity
@Immutable
@Table(name = "settlement_adjustments")
class SettlementAdjustment {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private UUID customerId;
    private UUID invoiceId;
    private String kind;

    @OneToOne
    @JoinColumn(name = "credit_note_id")
    private CreditNote creditNote;

    @OneToOne
    @JoinColumn(name = "tds_deduction_id")
    private TdsDeduction tdsDeduction;

    private BigDecimal amount;

    protected SettlementAdjustment() {
        // Required by JPA.
    }

    SettlementAdjustment(CreditNote creditNote, UUID organizationId, UUID customerId, UUID invoiceId,
            BigDecimal amount) {
        this("CREDIT_NOTE", organizationId, customerId, invoiceId, amount);
        this.creditNote = creditNote;
    }

    SettlementAdjustment(TdsDeduction tdsDeduction, UUID organizationId, UUID customerId, UUID invoiceId,
            BigDecimal amount) {
        this("TDS", organizationId, customerId, invoiceId, amount);
        this.tdsDeduction = tdsDeduction;
    }

    private SettlementAdjustment(String kind, UUID organizationId, UUID customerId, UUID invoiceId,
            BigDecimal amount) {
        this.kind = kind;
        this.organizationId = organizationId;
        this.customerId = customerId;
        this.invoiceId = invoiceId;
        this.amount = amount;
    }
}
