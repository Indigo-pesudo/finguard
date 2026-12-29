# 12. Anomaly alerts

- **Status:** accepted when the Phase 8B pull request is merged
- **Date:** 2026-12-28

## Context

Section 11 of the architecture names five rules. [Decision record 17](0017-budgets.md) adds two for budgets. This record covers what it left open, and how alerts are kept.

## Decision

**The rules**
- **Large expense:** over 2 times the median of its category, and more than 3 × 1.4826 median absolute deviations above
  it. The median comes from earlier expenses of the 12 months before, and there must be 8 of them.
- **Spending increase:** for each category, because "Travel went up" is easier to act on than "spending went up". A
  complete month is over 50% and at least ₹5,000 above the median of the 3 to 6 months before it. Months without
  expenses count as zero. If the median is zero, there is no percentage and no alert.
- **Overdue invoice:** something is still owed after the due date, from midnight in India.
- **Repeated delay:** at least 3 of a customer's last 5 paid invoices were over 7 days late. An invoice is paid on the
  date of its latest payment that is not reversed.
- **Possible duplicate:** the same vendor and amount within 3 days. The category may differ. Expenses without a vendor
  are not compared.
- Void expenses and invoices and reversed payments never count.
- Only expenses of the last 90 days and the last complete month raise new alerts, so the first check does not list
  years of history.

**Keeping alerts**
- A fingerprint says what an alert is about, for example one expense with its amount and category. The database allows
  it once per business, so checking again never repeats an alert.
- An alert is **open**, **dismissed**, or **resolved** when a check no longer finds its cause. A resolved alert opens
  again if the cause returns. A dismissed one stays dismissed, unless a new fingerprint shows that the facts changed.
- Age alone does not resolve an alert: a check goes back as far as the oldest open one.
- Each check locks the settings of the business, so two checks at once cannot get in each other's way.
- The figures, including what an amount was compared with, are stored together as `evidence`. The sentence is written
  when it is read, so wording can improve without changing data.

**When checks run**
- Every hour, FinGuard checks the businesses that have not been checked since midnight in India. A fixed time at night
  would be missed whenever the computer is off.
- Each business has its own transaction, so a problem with one does not stop the others. It is tried again an hour later.
- `finguard.alerts.daily-check=false` switches this off, as the tests do.

**Limits an Owner can change**
- Everyone can see them. Only an Owner can change them, and the activity log shows the old and new values.
- Saving checks again at once, so the open alerts always match the limits.
- The 12 months of history, the 90 days and the spread of 3 deviations are fixed, because they are hard to explain in
  a form and rarely need changing.

**Boundaries**
- `insights` reads through `InvoiceHistory` and `ExpenseHistory`, the public classes of their modules. The exception in
  [decision record 10](0010-dashboard-and-reports.md) is only for `reporting`.
- The rules use no database and no clock, so each limit has fast tests just below, at and above it.
- Owners and Accountants can check now and dismiss. Everyone can see alerts.
- Dismissing is in the audit log. Raising and resolving are not, because no person did them.

## Alternatives

- **Calculating alerts whenever the page opens:** always up to date, but nothing could be dismissed or remembered.
- **A foreign key to each kind of record:** stricter, but one column per kind, mostly empty. Records are never deleted,
  except drafts, which have no alerts.

## Limits

- Alerts are as old as the last check, so an invoice paid since then still shows as overdue.
- If a customer deducts TDS, the invoice stays partly paid. It shows as overdue, and never counts as paid late.
  Since Phase 11, TDS can be recorded ([decision record 16](0016-tds.md)), and the date of the last cash
  payment then decides.
- Regular payments of the same amount to one vendor within 3 days look like duplicates.
- Another late payment replaces an open "repeated delay" alert with a new one.
