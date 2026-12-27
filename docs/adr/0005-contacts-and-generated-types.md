# 5. Contacts and generated API types

- **Status:** accepted when the Phase 3 pull request is merged
- **Date:** 2026-12-27

## Context

Contacts are the first business records that others will refer to: invoices, payments and expenses
all need one. Every later feature will follow the same pattern, so this phase sets it.

## Decision

**Contacts**
- One contact can be a customer, a vendor or both.
- Contacts are archived, not deleted, and can be restored. An archived contact cannot be edited.
  The application's database role has no permission to delete contacts.
- The state is required, because GST depends on it. The GSTIN is optional and must match the state.
- Two contacts may share a name or a GSTIN. Branches and repeated names are normal.
- Editing needs the version the user saw. If someone saved in between, the answer is 409.
- `UNIQUE (organization_id, id)` is the target for later foreign keys, so the database itself will
  refuse an invoice that uses another business's contact.
- The repository has no method that works without a business ID.

**API types**
- `ApiDescriptionTest` writes `docs/openapi.json` from the real endpoints, and fails when it is out of date.
- `openapi-typescript` turns that file into `frontend/src/lib/api-types.ts`. CI fails when it is out of date.
- `springdoc-openapi` is a test dependency only, so the running application does not publish its description.
- Every field of a record is required, and `@Nullable` fields may be null.

**Forms**
- React Hook Form and Zod wait until Phase 4, when invoices need forms with many lines.

## Alternatives

- **Deleting unused contacts:** a second path with its own rules, for little benefit.
- **Reading the description from a running backend:** CI would need to start it for the frontend job.

## Consequences

- After an API change, two commands update the types. The README lists them.
- Later phases must decide whether archived contacts can be used. New invoices should not offer them.
- Searching reads all contacts of one business. That is fast enough for small businesses.
