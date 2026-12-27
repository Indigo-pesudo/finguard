package com.finguard.contacts;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import java.util.UUID;

/** Shortcuts for setting up contacts through the real API. */
public final class ContactApi {

    private ContactApi() {
    }

    public static String contactsOf(UUID organizationId) {
        return "/api/v1/organizations/" + organizationId + "/contacts";
    }

    public static String createContact(Browser browser, UUID organizationId, String json) {
        var response = browser.post(contactsOf(organizationId), json);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return response.json("$.id");
    }

    /** A customer in Maharashtra without a GSTIN. */
    public static String customer(String name) {
        return contact(name, true, false, "27", null);
    }

    public static String contact(String name, boolean customer, boolean vendor, String state, String gstin) {
        return """
                {"name": "%s", "customer": %s, "vendor": %s, "stateCode": "%s", "gstin": %s, "address": null}"""
                .formatted(name, customer, vendor, state, gstin == null ? "null" : "\"" + gstin + "\"");
    }
}
