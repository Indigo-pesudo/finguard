# 14. Cash forecast

- **Status:** accepted when the Phase 9B pull request is merged
- **Date:** 2026-12-29

## Context

Section 11 of the architecture describes a 13-week cash forecast. This record covers what it left open.

## Decision

**Weeks and cash**
- The first week starts today, not on Monday, so every week has 7 days. The forecast covers 91 days.
- It is calculated when the page opens and never stored, so it always matches the records. All queries see the same
  moment, so a payment recorded meanwhile cannot count twice.
- Cash now is the balance entered last, plus payments received and minus expenses paid after its date.

**Money in**
- An invoice is expected on its due date plus the customer's median delay. The median comes from their last 10 paid
  invoices, because older ones say less about today. Half a day is rounded to the later day.
- With under 3 paid invoices, the median of all customers is used, and with under 3 of those, the due date.
- Someone who usually pays early is expected today at the earliest.
- In the second scenario, every invoice comes in 14 days later than expected.

**Money out**
- Unpaid bills count on their due date, and overdue ones in the first week.
- A recurring expense counts on each due date whose month has no bill. If the date has passed, it counts in the first
  week and the page names it, so that a missing bill or link is noticed.
- Other spending is the median month of each category, from the last 3 to 6 complete months of payments. A month
  without payments counts as zero. The first month with any payment counts as complete.
- What was already paid in a month, and unpaid bills that will be paid in it, are taken off that month's estimate. An
  overdue bill is paid now, so it is taken off this month. The rest is spread evenly over the days that are left.

**Checks**
- One forecast is compared with figures worked out by hand, to the paisa.
- A backtest goes back to 580 days in 20 invented histories, hides what came later and compares. Money in was 49% wrong
  by week, compared with 106% when only due dates are used. Other spending was 13% wrong over 13 weeks, compared with
  119% for an average, which one large purchase distorts.
- Weekly errors are large because a payment that comes a few days late falls into another week. The data is invented, so
  this shows that the method works as intended, not how accurate it is for a real business.

## Alternatives

- **Storing each forecast:** could show how it changed, but a stored one is wrong after the next payment.
- **Counting overdue invoices with a guess:** makes the position look better than it may be.
- **Paying the whole estimate at the end of a month:** hides a low point in the middle of it.

## Limits

- A bill that is not linked to its recurring expense counts together with it.
- New sales, seasons, loans, tax payments and withdrawals are missing. The page says so.
- If a customer deducts TDS, less comes in than shown. TDS that is already recorded is
  left out ([decision record 16](0016-tds.md)).
- If the first recorded month was not a whole one, the usual spending can be too low until 7 months have been recorded.
