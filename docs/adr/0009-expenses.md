# 9. Expenses

- **Status:** accepted when the Phase 6A pull request is merged
- **Date:** 2026-12-27

## Context

Section 7 of the architecture describes paying, reopening and voiding expenses. This record covers what it left open.

## Decision

**Recording**
- An amount includes any GST. FinGuard does not calculate input tax credit, and the form says so.
- A vendor is optional, because small costs such as tea or parking often have none. A description is required.
- Expense and payment dates cannot be in the future. A due date can. A payment can be before the expense date,
  because paying in advance is normal.
- Recording uses an idempotency key, as customer payments do. The category is locked before the key is looked up,
  so a form sent twice at once waits, and then gets the first expense.
- The other actions need no key. They send the version the user saw, so a second click is refused.

**Categories**
- Every business starts with the same 12, and Owners and Accountants can add or archive some.
- They are added in the transaction that creates the business. The `organization` module publishes an event and
  `expenses` listens, so `organization` does not depend on `expenses`.
- A category cannot be renamed, because that would change the meaning of old expenses.
- An archived category or vendor stays on the expenses that have it, but cannot be chosen again.

**Protection in the database**
- A paid or void expense cannot be changed. [Decision record 13](0013-recurring-expenses-and-cash-balances.md) added one
  exception: the recurring expense that a paid one belongs to.
- A payment must be the full amount of its expense. It can be reversed once, and never changed or deleted.

## Alternatives

- **Categories added on first use:** simpler, but the first person to look at the list would change data.
- **A stored status:** faster to filter, but it can disagree with the payments.

## Limits

- Part payments, vendor refunds and uploaded bills are not supported.
- The status rule exists twice: in `ExpenseResponse` for one expense and in `ExpenseRepository` for lists.
  A test checks that they agree.
