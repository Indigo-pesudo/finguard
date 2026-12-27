package com.finguard.contacts.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.internal.ContactResponse.ContactPage;
import com.finguard.shared.ApiException;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each change locks the contact, and is saved together with its audit event. */
@Service
class ContactService {

    static final int PAGE_SIZE = 50;
    private static final String RECORD_TYPE = "CONTACT";

    private final ContactRepository contacts;
    private final AuditLog audit;
    private final Clock clock;

    ContactService(ContactRepository contacts, AuditLog audit, Clock clock) {
        this.contacts = contacts;
        this.audit = audit;
        this.clock = clock;
    }

    /** Sorted by name. {@code search} matches any part of the name. */
    @Transactional(readOnly = true)
    public ContactPage search(UUID organizationId, String search, @Nullable ContactType type, boolean archived,
            int page) {
        var text = search.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        var found = contacts.search(organizationId, archived, type == ContactType.CUSTOMER,
                type == ContactType.VENDOR, "%" + text + "%", PageRequest.of(page, PAGE_SIZE));
        return new ContactPage(found.map(ContactResponse::from).getContent(), found.hasNext());
    }

    @Transactional(readOnly = true)
    public ContactResponse get(UUID organizationId, UUID contactId) {
        return contacts.findByOrganizationIdAndId(organizationId, contactId).map(ContactResponse::from)
                .orElseThrow(ContactService::notFound);
    }

    @Transactional
    public ContactResponse create(UUID organizationId, UUID userId, ContactDetails details) {
        details.check();
        var contact = contacts.saveAndFlush(new Contact(organizationId, details, clock.instant()));
        audit.record(organizationId, userId, "CONTACT_CREATED", RECORD_TYPE, contact.getId(),
                Change.between(Map.of(), contact.values()));
        return ContactResponse.from(contact);
    }

    /** {@code expectedVersion} is the version the user was looking at, so no one's edit is lost unseen. */
    @Transactional
    public ContactResponse update(UUID organizationId, UUID userId, UUID contactId, long expectedVersion,
            ContactDetails details) {
        details.check();
        var contact = findAndLock(organizationId, contactId);
        if (contact.getVersion() != expectedVersion) {
            throw ApiException.changedBySomeoneElse();
        }
        if (contact.isArchived()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTACT_ARCHIVED",
                    "This contact is archived. Restore it before making changes.");
        }
        var name = contact.getName();
        var changes = contact.apply(details);
        if (!changes.isEmpty()) {
            contacts.flush();
            // Always names the contact, so the event makes sense by itself.
            changes.putIfAbsent("name", new Change(name, name));
            audit.record(organizationId, userId, "CONTACT_UPDATED", RECORD_TYPE, contactId, changes);
        }
        return ContactResponse.from(contact);
    }

    /** Hides the contact from normal lists. Archiving twice changes nothing. */
    @Transactional
    public ContactResponse archive(UUID organizationId, UUID userId, UUID contactId) {
        var contact = findAndLock(organizationId, contactId);
        if (!contact.isArchived()) {
            contact.archive(clock.instant());
            recordArchiving(organizationId, userId, contact, "CONTACT_ARCHIVED");
        }
        return ContactResponse.from(contact);
    }

    @Transactional
    public ContactResponse restore(UUID organizationId, UUID userId, UUID contactId) {
        var contact = findAndLock(organizationId, contactId);
        if (contact.isArchived()) {
            contact.restore();
            recordArchiving(organizationId, userId, contact, "CONTACT_RESTORED");
        }
        return ContactResponse.from(contact);
    }

    private void recordArchiving(UUID organizationId, UUID userId, Contact contact, String action) {
        contacts.flush();
        audit.record(organizationId, userId, action, RECORD_TYPE, contact.getId(),
                Map.of("name", new Change(contact.getName(), contact.getName())));
    }

    private Contact findAndLock(UUID organizationId, UUID contactId) {
        return contacts.findAndLock(organizationId, contactId).orElseThrow(ContactService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This contact does not exist.");
    }
}
