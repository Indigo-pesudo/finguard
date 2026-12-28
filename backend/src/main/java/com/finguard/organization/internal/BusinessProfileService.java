package com.finguard.organization.internal;

import com.finguard.organization.BusinessProfiles;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BusinessProfileService implements BusinessProfiles {

    private final OrganizationRepository organizations;

    BusinessProfileService(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @Override
    @Transactional(readOnly = true)
    public BusinessProfile get(UUID organizationId) {
        var o = organizations.findById(organizationId).orElseThrow(MembershipAccess::notFound);
        return new BusinessProfile(o.getLegalName(), o.getAddress(), o.getStateCode(), o.getGstStatus(), o.getGstin(),
                o.getInvoicePrefix(), o.isRoundOffEnabled());
    }
}
