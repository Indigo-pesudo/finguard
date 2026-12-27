package com.finguard.organization.internal;

import com.finguard.audit.AuditLog.Change;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "organizations")
class Organization {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private String legalName;
    private String address;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String stateCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private GstStatus gstStatus;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String gstin;

    private String invoicePrefix;
    private boolean roundOffEnabled;

    @Version
    private long version;

    private Instant createdAt;

    protected Organization() {
        // Required by JPA.
    }

    Organization(BusinessDetails details, Instant createdAt) {
        this.createdAt = createdAt;
        apply(details);
    }

    /** Applies new details and returns only the fields that changed. */
    Map<String, Change> apply(BusinessDetails details) {
        var before = values();
        legalName = details.legalName();
        address = details.address();
        stateCode = details.stateCode();
        gstStatus = details.gstStatus();
        gstin = details.gstin();
        invoicePrefix = details.invoicePrefix();
        roundOffEnabled = details.roundOffEnabled();

        var changes = new LinkedHashMap<String, Change>();
        values().forEach((field, after) -> {
            if (!Objects.equals(before.get(field), after)) {
                changes.put(field, new Change(before.get(field), after));
            }
        });
        return changes;
    }

    /** Current values by field name, as recorded in the audit log. */
    Map<String, Object> values() {
        var values = new LinkedHashMap<String, Object>();
        values.put("legalName", legalName);
        values.put("address", address);
        values.put("stateCode", stateCode);
        values.put("gstStatus", gstStatus == null ? null : gstStatus.name());
        values.put("gstin", gstin);
        values.put("invoicePrefix", invoicePrefix);
        values.put("roundOffEnabled", roundOffEnabled);
        return values;
    }

    UUID getId() {
        return id;
    }

    String getLegalName() {
        return legalName;
    }

    String getAddress() {
        return address;
    }

    String getStateCode() {
        return stateCode;
    }

    GstStatus getGstStatus() {
        return gstStatus;
    }

    String getGstin() {
        return gstin;
    }

    String getInvoicePrefix() {
        return invoicePrefix;
    }

    boolean isRoundOffEnabled() {
        return roundOffEnabled;
    }

    long getVersion() {
        return version;
    }
}
