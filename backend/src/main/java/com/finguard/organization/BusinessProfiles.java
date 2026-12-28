package com.finguard.organization;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Details of a business for other modules. Callers must already have checked access. */
public interface BusinessProfiles {

    BusinessProfile get(UUID organizationId);

    record BusinessProfile(String legalName, String address, String stateCode, GstStatus gstStatus,
            @Nullable String gstin, String invoicePrefix, boolean roundOffEnabled) {
    }
}
