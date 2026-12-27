package com.finguard.organization.internal;

import com.finguard.organization.GstStatus;
import com.finguard.organization.Role;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** {@code role} is the caller's own role in this business. */
record OrganizationResponse(UUID id, String legalName, String address, String stateCode, GstStatus gstStatus,
        @Nullable String gstin, String invoicePrefix, boolean roundOffEnabled, long version, Role role) {

    static OrganizationResponse from(Organization o, Role role) {
        return new OrganizationResponse(o.getId(), o.getLegalName(), o.getAddress(), o.getStateCode(),
                o.getGstStatus(), o.getGstin(), o.getInvoicePrefix(), o.isRoundOffEnabled(), o.getVersion(), role);
    }
}
