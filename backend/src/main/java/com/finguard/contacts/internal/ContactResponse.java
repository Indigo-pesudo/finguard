package com.finguard.contacts.internal;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record ContactResponse(UUID id, String name, boolean customer, boolean vendor, String stateCode,
        @Nullable String gstin, @Nullable String address, boolean archived, long version) {

    static ContactResponse from(Contact c) {
        return new ContactResponse(c.getId(), c.getName(), c.isCustomer(), c.isVendor(), c.getStateCode(),
                c.getGstin(), c.getAddress(), c.isArchived(), c.getVersion());
    }

    record ContactPage(List<ContactResponse> contacts, boolean hasMore) {
    }
}
