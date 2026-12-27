package com.finguard.organization;

import java.util.UUID;

/** Published in the transaction that creates a business, so other modules can add what every business starts with. */
public record OrganizationCreated(UUID organizationId) {
}
