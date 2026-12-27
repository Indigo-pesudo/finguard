# 6. Tax rates and draft invoices

- **Status:** accepted when the Phase 4A pull request is merged
- **Date:** 2026-12-27

## Context

Section 8 of the architecture sets the calculation rules. This record covers what it left open for
tax rates and drafts. Issuing, numbering, permanent copies and voiding follow in Phase 4B.

## Decision

**Tax rates**
- A user enters the whole rate, such as 18%. FinGuard stores CGST 9%, SGST 9% and IGST 18%, so the halves
  always match the whole.
- Rates are never edited. An Owner retires a rate and adds another. The application's database role
  cannot delete rates or change percentages.
- A rate has a first day and an optional last day, compared with the invoice date.
- SGST is shown as UTGST when the seller is in Andaman and Nicobar Islands, Chandigarh, Dadra and Nagar
  Haveli and Daman and Diu, Ladakh or Lakshadweep.

**Calculation**
- `InvoiceCalculationService` and `TaxCalculationService` do not use the database. `Money` is the only
  class that rounds.
- Expected results in `CalculationTest` were worked out by hand.
- The database repeats the arithmetic in check constraints, so a wrong total cannot be saved.
- Money travels as text in the API. The browser formats it but never calculates with it.

**Drafts**
- Saving a draft calculates it and replaces all its lines. Amounts change only when it is saved, so the
  screen shows the saved amounts separately from the form.
- Saving or deleting needs the version the user saw. Changing only a line also raises the version.
- Only an active customer of the same business can be chosen.
- Unit and HSN/SAC are optional.
- The invoice date can be in the future while it is a draft. Phase 4B checks it when issuing.

**Forms**
- React Hook Form handles the invoice form, because its lines can be added and removed. Zod only finds empty
  fields. Every other rule exists once, in the backend.

## Alternatives

- **Editing rates:** a draft could then show a percentage that its named rate no longer has.
- **Calculating while typing:** needs either a second calculator in TypeScript or a request for each key.

## Consequences

- After a business changes its state, GST status or round-off setting, drafts keep their old amounts until
  they are saved again. Phase 4B must recalculate before issuing.
- The UTGST list is based on section 2(8) of the UTGST Act, 2017, as amended in 2020. It was checked
  against published copies, because the official site could not be opened. **An accountant should confirm it.**
