# 10. Dashboard and reports

- **Status:** accepted when the Phase 6B pull request is merged
- **Date:** 2026-12-27

## Context

The architecture says that spending uses the expense date and cash movement uses the paid date. This record covers
how the figures are calculated and shown.

## Decision

**What each figure means**
- **Money in and out:** payments dated within the period that are not reversed. Both days are included.
- **Still open:** unpaid today, whatever the period is. A past balance is not calculated.
- **Who owes you:** the same amounts by customer and days after the due date. Due today is not late.
- **Spending:** expenses dated within the period, paid or not, without void ones. It can differ from money out.
- **Corrections:** reversed payments, by their original date, because that is the period whose totals changed.

**How they are calculated**
- `reporting` reads the tables of other modules with plain SQL and never changes them. This is the one exception to
  "modules use each other's public classes": loading every record through those classes to add it up would be slow.
- What customers owe comes from the view `invoice_balances`, as everywhere else.
- Each report is one SQL statement, so its figures come from the same moment. PostgreSQL does the adding, except
  for the spending total, which adds the category amounts exactly.
- Tests compare every figure with a dataset added up by hand, and compare the dashboard with the filtered lists.

**The page**
- The dashboard is the first page of a business. The details form moved to its own tab.
- Figures and tables only. Charts would need a library and can come later.
- While another period loads, the old figures disappear, so they are never read as the new ones.

## Alternatives

- **Stored monthly totals:** faster for very large businesses, but they can disagree with the records.
- **Public classes for each module's totals:** stricter boundaries, but one report would no longer be one statement.

## Limits

- TDS that a customer deducted still shows as owed. Since Phase 11, TDS can be recorded ([decision record 16](0016-tds.md)),
  and is then no longer owed.
- Void expenses and invoices are not listed under Corrections. The lists can be filtered by "Void".
- The list of customers who owe money has no pages.
- There are no exports, past balances or profit and loss statement. Difference is cash movement, not profit.
