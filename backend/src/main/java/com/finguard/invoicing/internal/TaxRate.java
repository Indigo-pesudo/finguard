package com.finguard.invoicing.internal;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** Never edited, only retired. Existing invoices therefore always match the rate they name. */
@Entity
@Table(name = "tax_rates")
class TaxRate {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private TaxTreatment treatment;

    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Instant retiredAt;
    private Instant createdAt;

    @ElementCollection
    @CollectionTable(name = "tax_rate_components", joinColumns = @JoinColumn(name = "tax_rate_id"))
    @BatchSize(size = 100)
    private Set<TaxRateComponent> components = new HashSet<>();

    protected TaxRate() {
        // Required by JPA.
    }

    /** {@code percentage} is the whole GST rate. Half of it is CGST and half SGST within a state. */
    TaxRate(UUID organizationId, String name, TaxTreatment treatment, @Nullable BigDecimal percentage,
            LocalDate effectiveFrom, @Nullable LocalDate effectiveTo, Instant createdAt) {
        this.organizationId = organizationId;
        this.name = name;
        this.treatment = treatment;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
        this.createdAt = createdAt;
        if (percentage != null) {
            // Exact: half of a number with two decimals has at most three.
            var half = percentage.divide(BigDecimal.TWO);
            components.add(new TaxRateComponent(organizationId, SupplyType.INTRA_STATE, TaxType.CGST, half));
            components.add(new TaxRateComponent(organizationId, SupplyType.INTRA_STATE, TaxType.SGST, half));
            components.add(new TaxRateComponent(organizationId, SupplyType.INTER_STATE, TaxType.IGST, percentage));
        }
    }

    /** The whole GST rate, or null for nil-rated and exempt. */
    @Nullable BigDecimal percentage() {
        return components.stream().filter(c -> c.taxType() == TaxType.IGST).map(TaxRateComponent::percentage)
                .findFirst().orElse(null);
    }

    boolean appliesOn(LocalDate date) {
        return !date.isBefore(effectiveFrom) && (effectiveTo == null || !date.isAfter(effectiveTo));
    }

    void retire(Instant now) {
        retiredAt = now;
    }

    boolean isRetired() {
        return retiredAt != null;
    }

    /** As recorded in the audit log. */
    Map<String, Object> values() {
        var values = new LinkedHashMap<String, Object>();
        values.put("taxRate", name);
        values.put("treatment", treatment.name());
        values.put("percentage", percentage() == null ? null : percentage().stripTrailingZeros().toPlainString());
        values.put("effectiveFrom", effectiveFrom.toString());
        values.put("effectiveTo", effectiveTo == null ? null : effectiveTo.toString());
        return values;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    TaxTreatment getTreatment() {
        return treatment;
    }

    LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    LocalDate getEffectiveTo() {
        return effectiveTo;
    }

    Set<TaxRateComponent> getComponents() {
        return components;
    }
}
