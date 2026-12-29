# 8. Payments and balances

- **Status:** accepted when the Phase 5 pull request is merged
- **Date:** 2026-12-27

## Context

Sections 6 and 7 of the architecture describe payments, allocations, reversals and duplicate submissions.
This record covers what they left open.

## Decision

**Balance**
- The database view `invoice_balances` is the only definition of what is still owed: the invoice total minus
  its payments that are not reversed. The invoice list, each invoice and the payment limit all use it.
- Paid, partly paid, unpaid and overdue are calculated from it and never stored.
- An invoice is overdue from the day after its due date, in Indian time. An invoice for ₹0 counts as paid.

**Recording**
- The payment date cannot be in the future, but it can be before the invoice date. Customers sometimes pay
  first, and a stricter rule would make people enter a false date.
- Methods are UPI, bank transfer, cash, cheque, card and other, with an optional reference.
- An archived customer can still pay. Open the invoice to record it.

**Locking**
- Recording, reversing and voiding all lock the invoices first, in the order of their IDs. Two people can
  therefore never pay more than is owed, and cannot block each other forever.
- The idempotency key is looked up after locking. A form sent twice at once waits, then gets the first payment.

**Permanent records**
- The application's database role can add payments, allocations and reversals, but not change or delete them.
- A reversal is a separate row, so the payment stays exactly as it was recorded.

## Alternatives

- **A stored balance on the invoice:** faster to read, but it can disagree with the payments.
- **Locking the payment when reversing:** this would need permission to change payments.

## Limits

- **TDS:** FinGuard cannot record tax that a customer deducted. The invoice stays partly paid and can become
  overdue. Do not enter TDS as money received. Since Phase 11, TDS can be recorded ([decision record 16](0016-tds.md)).
- Advances without an invoice and refunds are not supported. [Decision record 15](0015-credit-notes.md) covers credit
  notes, which also lower the balance.
