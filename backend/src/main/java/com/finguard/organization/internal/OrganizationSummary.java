package com.finguard.organization.internal;

import com.finguard.organization.Role;
import java.util.UUID;

record OrganizationSummary(UUID id, String legalName, Role role) {
}
