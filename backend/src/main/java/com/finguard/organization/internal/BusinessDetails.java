package com.finguard.organization.internal;

import com.finguard.organization.GstStatus;
import com.finguard.shared.ApiException;
import com.finguard.shared.Gstin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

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

        @Nullable String gstin,

        @NotNull(message = "Enter an invoice prefix.")
        @Pattern(regexp = "[A-Z0-9]{1,4}", message = "Use 1 to 4 letters or digits.")
        String invoicePrefix,

        boolean roundOffEnabled) {

    BusinessDetails {
        legalName = strip(legalName);
        address = strip(address);
        gstin = Gstin.normalize(gstin);
        invoicePrefix = upper(invoicePrefix);
    }

    /** Rules that involve more than one field. */
    void check() {
        if (gstStatus == GstStatus.UNREGISTERED && gstin != null) {
            throw ApiException.invalidField("gstin", "An unregistered business has no GSTIN.");
        }
        if (gstStatus != GstStatus.UNREGISTERED && gstin == null) {
            throw ApiException.invalidField("gstin", "Enter the GSTIN of this registered business.");
        }
        Gstin.check(stateCode, gstin);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static String upper(String value) {
        return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
    }
}
