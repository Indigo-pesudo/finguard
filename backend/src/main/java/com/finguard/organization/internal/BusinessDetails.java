package com.finguard.organization.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.Gstin;
import com.finguard.shared.IndianState;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

record BusinessDetails(
        @NotBlank(message = "Enter the legal name.")
        @Size(max = 200, message = "Use a name of up to 200 characters.")
        String legalName,

        @NotBlank(message = "Enter the address.")
        @Size(max = 500, message = "Use an address of up to 500 characters.")
        String address,

        @NotBlank(message = "Choose a state.")
        String stateCode,

        @NotNull(message = "Choose a GST status.")
        GstStatus gstStatus,

        String gstin,

        @NotNull(message = "Enter an invoice prefix.")
        @Pattern(regexp = "[A-Z0-9]{1,4}", message = "Use 1 to 4 letters or digits.")
        String invoicePrefix,

        boolean roundOffEnabled) {

    BusinessDetails {
        legalName = strip(legalName);
        address = strip(address);
        gstin = upper(gstin);
        if (gstin != null && gstin.isEmpty()) {
            gstin = null;
        }
        invoicePrefix = upper(invoicePrefix);
    }

    /** Rules that involve more than one field. */
    void check() {
        if (IndianState.fromCode(stateCode).isEmpty()) {
            throw ApiException.invalidField("stateCode", "Choose a state from the list.");
        }
        if (gstStatus == GstStatus.UNREGISTERED) {
            if (gstin != null) {
                throw ApiException.invalidField("gstin", "An unregistered business has no GSTIN.");
            }
            return;
        }
        if (gstin == null) {
            throw ApiException.invalidField("gstin", "Enter the GSTIN of this registered business.");
        }
        if (!Gstin.isValid(gstin)) {
            throw ApiException.invalidField("gstin", "This is not a valid GSTIN. Check for typing mistakes.");
        }
        if (!gstin.startsWith(stateCode)) {
            throw ApiException.invalidField("gstin", "This GSTIN belongs to a different state.");
        }
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static String upper(String value) {
        return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
    }
}
