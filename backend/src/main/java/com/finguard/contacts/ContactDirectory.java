package com.finguard.contacts;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Contacts for other modules. Contacts of another business are never returned. */
public interface ContactDirectory {

    /** In no particular order, and without those that do not exist in this business. */
    List<ContactSummary> find(UUID organizationId, Collection<UUID> contactIds);

    /** Every contact, archived ones too, in no particular order. */
    List<ContactSummary> all(UUID organizationId);

    record ContactSummary(UUID id, String name, boolean customer, boolean vendor, boolean archived,
            String stateCode, @Nullable String gstin, @Nullable String address) {
    }
}
