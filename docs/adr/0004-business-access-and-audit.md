# 4. Business access and the audit log

- **Status:** accepted when the Phase 2 pull request is merged
- **Date:** 2026-12-27

## Context

All businesses share the same tables, so one forgotten check could show one business's data to
another. The architecture requires checks on every request and an audit log that cannot have gaps.
This record explains how both are enforced.

## Decision

**Access**
- Every endpoint under `/api/v1/organizations/{organizationId}` names its permission with
  `@RequiresPermission`. One interceptor checks it before the endpoint runs, in any module.
- An endpoint without the annotation is refused, so forgetting it is safe.
- `Permission` holds the matrix from section 2 of the architecture. Each phase adds its own rows.
- Someone who is not a member gets 404, exactly as if the business did not exist. A member without the
  right role gets 403.
- Roles are read from the database on every request, so changes apply at once.
- `TenantAccessTest` lists every such endpoint, and fails if one is missing. It tries each one with
  every role, as an outsider, and with another business's records.

**Changes to members and details**
- Each change locks the business row, then checks the user's role again. Two Owners removing each other
  at the same moment therefore cannot leave a business without an Owner.
- Editing details needs the version the user saw. If someone saved in between, the answer is 409.

**Audit log**
- An event is written in the same transaction as its change, and recording one without a transaction fails.
- The application's database role cannot update or delete events.
- Events keep the person's name as it was at the time, and only the fields that changed.
- The audit endpoint is in the `organization` module. In `audit` it would need `organization`'s access
  rules, while `organization` needs `audit` to record events: a circle.

**GST details**
- Registered businesses need a GSTIN, and unregistered ones cannot have one. Its format, check digit and
  state must be right. This does not prove that it is active.
- The retired state codes 25 and 28 are not offered.

**Module boundaries**
- Classes in an `internal` package are private to their module. Spring Modulith checks this in tests only.

## Alternatives

- **Checks inside each service method:** nothing would notice a forgotten one.
- **PostgreSQL row-level security:** a possible extra layer later, as the architecture says.
- **Database triggers for the audit log:** they cannot tell who made a change or why.

## Consequences

- Adding a business endpoint means adding a permission and a line in `TenantAccessTest`.
- An Owner adding a member learns whether an email has an account. Registration already reveals this.
- People are added without being asked, and only an Owner can remove them.
- The database owner, `finguard_migrator`, can still change the audit log.
- Members and businesses are listed without pages, which suits small businesses.
