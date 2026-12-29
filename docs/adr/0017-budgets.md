# 17. Budgets

- **Status:** accepted when the Phase 12 pull request is merged
- **Date:** 2026-12-29

## Context

The "spending increase" alert compares a complete month with earlier ones. It comes after the money is spent, and says
nothing about what the owner planned. A budget is that plan.

## Decision

**What counts**
- A budget is a monthly limit for one expense category. Unused money does not carry over.
- Spending counts by expense date, paid or not, including GST. Void expenses never count. This is the same as "Spending
  by category" on the dashboard.

**Changing a limit**
- A limit applies from its month on, until the next change. Earlier months keep theirs, so old comparisons stay true.
- A new limit replaces limits that were planned for later months, because "from this month on" should mean what it says.
- A month that is over in India cannot change. The current month can.
- `budgets` has one row for each change. A row without an amount means no limit from that month on.
- An archived category can lose its limit, but not get a new one.
- Everyone can see budgets. Only an Owner can change them, as for the alert limits. The activity log has the old and new
  limit. If two Owners change one at the same time, the later one counts and both are in the log.

**Alerts**
- "Close to a budget" from exactly 80%, and "Over a budget" above 100%. Spending exactly the limit is not over it.
- Only one of them is open for a category and month: going over resolves the first.
- The current month and the last raise alerts. The last one matters because bills are often entered late.
- The fingerprint contains the limit, so a dismissed alert returns only if the limit changes.
- 80% is fixed. It can become a setting if someone needs it.

**Where it lives**
- `expenses` owns budgets, because they belong to its categories. `insights` reads them through `Budgets`.
- One query compares limits and spending for the page, the dashboard and the alerts, so they always agree.

## Alternatives

- **One limit per category without history:** simpler, but a change would rewrite what past months are compared with.
- **A limit entered for every month:** exact, but twelve times the typing.
- **Counting payments instead of expenses:** matches the bank, but a large unpaid bill would stay hidden.

## Limits

- Alerts follow the next daily check or "Check now". The Budgets page and the dashboard are always up to date.
- There are no yearly budgets, no total budget and no budgets for income. The forecast does not use budgets.
