package com.finguard.contacts.internal;

import com.finguard.contacts.ContactDirectory;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ContactDirectoryService implements ContactDirectory {

    private final ContactRepository contacts;

    ContactDirectoryService(ContactRepository contacts) {
        this.contacts = contacts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContactSummary> find(UUID organizationId, Collection<UUID> contactIds) {
        return contacts.findByOrganizationIdAndIdIn(organizationId, contactIds).stream()
                .map(ContactDirectoryService::summary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContactSummary> all(UUID organizationId) {
        return contacts.findByOrganizationId(organizationId).stream().map(ContactDirectoryService::summary).toList();
    }

    private static ContactSummary summary(Contact c) {
        return new ContactSummary(c.getId(), c.getName(), c.isCustomer(), c.isVendor(), c.isArchived(),
                c.getStateCode(), c.getGstin(), c.getAddress());
    }
}
