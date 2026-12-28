package com.finguard.organization;

import static org.assertj.core.api.Assertions.assertThat;

import com.finguard.Browser;
import java.util.UUID;

/** Shortcuts for setting up users and businesses through the real API. */
public final class BusinessApi {

    public static final String ORGANIZATIONS = "/api/v1/organizations";
    public static final String VALID_GSTIN = "27AAPFU0939F1ZV";

    private BusinessApi() {
    }

    /** Registers a user and leaves them logged in. */
    public static Browser register(int port, String name) {
        var browser = new Browser(port);
        var response = browser.post("/api/v1/auth/register", """
                {"email": "%s@example.com", "displayName": "%s", "password": "correct horse battery"}"""
                .formatted(name.toLowerCase(), name));
        assertThat(response.status()).isEqualTo(201);
        return browser;
    }

    public static String userId(Browser browser) {
        return browser.get("/api/v1/auth/me").json("$.id");
    }

    public static UUID createBusiness(Browser browser, String legalName) {
        var response = browser.post(ORGANIZATIONS, details(legalName));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return UUID.fromString(response.json("$.id"));
    }

    public static void addMember(Browser owner, UUID organizationId, String name, String role) {
        var response = owner.post(ORGANIZATIONS + "/" + organizationId + "/members", member(name, role));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
    }

    public static String member(String name, String role) {
        return "{\"email\": \"%s@example.com\", \"role\": \"%s\"}".formatted(name.toLowerCase(), role);
    }

    /** An unregistered business in Maharashtra. */
    public static String details(String legalName) {
        return details(legalName, "27", "UNREGISTERED", null, "INV");
    }

    public static String details(String legalName, String state, String gstStatus, String gstin, String prefix) {
        return """
                {"legalName": "%s", "address": "1 Test Road, Pune", "stateCode": "%s", "gstStatus": "%s",
                 "gstin": %s, "invoicePrefix": "%s", "roundOffEnabled": false}"""
                .formatted(legalName, state, gstStatus, gstin == null ? "null" : "\"" + gstin + "\"", prefix);
    }
}
