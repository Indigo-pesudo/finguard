package com.finguard.contacts.internal;

import com.finguard.shared.ApiException;
import com.finguard.shared.Gstin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

record ContactDetails(
        @NotBlank(message = "Enter a name.")
        @Size(max = 200, message = "Use a name of up to 200 characters.")
        String name,

        boolean customer,

        boolean vendor,

        @NotBlank(message = "Choose a state.")
        String stateCode,

        @Nullable String gstin,

        @Nullable
        @Size(max = 500, message = "Use an address of up to 500 characters.")
        String address) {

    ContactDetails {
        name = name == null ? null : name.strip();
        gstin = Gstin.normalize(gstin);
        address = address == null || address.isBlank() ? null : address.strip();
    }

    /** Rules that involve more than one field. */
    void check() {
        if (!customer && !vendor) {
            throw ApiException.invalidField("customer", "Choose customer, vendor or both.");
        }
        Gstin.check(stateCode, gstin);
    }
}
