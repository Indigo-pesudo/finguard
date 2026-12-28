package com.finguard.contacts.internal;

import com.finguard.audit.AuditLog.Change;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "contacts")
class Contact {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID organizationId;
    private String name;
    private boolean customer;
    private boolean vendor;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String stateCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String gstin;

    private String address;
    private Instant archivedAt;

    @Version
    private long version;

    private Instant createdAt;

    protected Contact() {
        // Required by JPA.
    }

    Contact(UUID organizationId, ContactDetails details, Instant createdAt) {
        this.organizationId = organizationId;
        this.createdAt = createdAt;
        apply(details);
    }

    /** Applies new details and returns only the fields that changed. */
    Map<String, Change> apply(ContactDetails details) {
        var before = values();
        name = details.name();
        customer = details.customer();
        vendor = details.vendor();
        stateCode = details.stateCode();
        gstin = details.gstin();
        address = details.address();
        return Change.between(before, values());
    }

    /** Current values by field name, as recorded in the audit log. */
    Map<String, Object> values() {
        var values = new LinkedHashMap<String, Object>();
        values.put("name", name);
        values.put("customer", customer);
        values.put("vendor", vendor);
        values.put("stateCode", stateCode);
        values.put("gstin", gstin);
        values.put("address", address);
        return values;
    }

    boolean isArchived() {
        return archivedAt != null;
    }

    void archive(Instant now) {
        archivedAt = now;
    }

    void restore() {
        archivedAt = null;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    boolean isCustomer() {
        return customer;
    }

    boolean isVendor() {
        return vendor;
    }

    String getStateCode() {
        return stateCode;
    }

    String getGstin() {
        return gstin;
    }

    String getAddress() {
        return address;
    }

    long getVersion() {
        return version;
    }
}
