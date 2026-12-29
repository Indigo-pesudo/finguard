# 13. Recurring expenses and cash balances

- **Status:** accepted when the Phase 9A pull request is merged
- **Date:** 2026-12-29

## Context

Section 11 of the architecture needs two things before a cash forecast can be built: the costs that come back, and how
much cash there was on a day. This record covers how both are stored. [Decision record 14](0014-cash-forecast.md) covers the forecast itself.

## Decision

**Recurring expenses**
- One is due every month, every 3 months or every year. All due dates are counted from the first one, so the 31st
  becomes 28 February and then 31 March again.
- It is only a plan. FinGuard never records or pays a bill by itself.
- An optional last day ends it. A last day before the first due date cancels it. It is never deleted.
- Everyone can see them. Owners and Accountants can change them, with the same permissions as expenses.

**Bills**
- An expense can be the bill of one recurring expense for one month. The database allows one bill per month that is not
  void, so a forecast cannot count a bill and its schedule together.
- The month is stored, not the due date. Moving rent from the 5th to the 7th keeps every link.
- From the first due date on, a bill must be for a month in which the expense is due. Before it, any month is allowed,
  because earlier bills can have followed another rhythm.
- FinGuard suggests expenses of the last 12 months with the same category, and the same vendor if there is one. The user
  confirms each of them.

**Paid expenses**
- The link of a paid expense can change, because most past bills are paid. The database trigger from Phase 6 still
  refuses every other change, and a void expense cannot change at all.
- The link has its own request, so editing an expense never changes it. Each change is in the activity log.

**Cash balances**
- A balance is the total at the end of a day in India. It can be below zero, for an overdraft.
- Balances are only added. The one entered last counts, whatever its date, so a wrong date can be corrected too.
- Owners and Accountants can enter them. Everyone can see them.

## Alternatives

- **A separate table for links:** `expenses` would stay untouched, but the database could not ignore void expenses when
  it checks that a month has one bill.
- **Reopening a paid expense to link it:** needs no exception, but would add false corrections to the reports.
- **The newest date counts, not the last entry:** a balance entered with a date that is too late could not be corrected.

## Limits

- Weekly costs, and two bills of one recurring expense in the same month, are not supported.
- Creating a recurring expense has no idempotency key. If the connection is lost, check the list before trying again.
- A business has one balance for all its accounts together.
