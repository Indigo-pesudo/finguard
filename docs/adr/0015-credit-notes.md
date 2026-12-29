# 15. Credit notes

- **Status:** accepted when the Phase 10 pull requests are merged
- **Date:** 2026-12-29

## Context

An issued invoice never changes, but goods come back and prices turn out wrong. A credit note lowers what the customer
owes. The architecture names it as the first extension, with a table for everything besides cash that settles an invoice.

Rule 53(1A) of the CGST Rules lists what a credit note must show. The
[edition read](https://cbic-gst.gov.in/pdf/24092021-CGST-Rules-2017-Part-A-Rules.pdf) is the official one of
September 2021.

## Decision

**What can be credited**
- One credit note belongs to one issued invoice. The user enters an amount before tax for each line.
- It cannot be more than what is left on the line, or more in total than what is still owed. So a fully paid invoice
  cannot be credited: FinGuard cannot record money that a business owes to a customer.
- The date is between the invoice date and today, and not before the latest credit note.

**Amounts**
- Tax comes from the percentages saved on the invoice, not from today's rates.
- The credit that uses up a line takes exactly the tax that is left on it. The one that uses up the invoice also takes
  its round-off. Several credits therefore add up to the invoice, to the paisa.
- The user sees a preview first. If the total has changed by the time it is issued, nothing is saved.

**Balance**
- Each credit note has one row in `settlement_adjustments`. A foreign key that includes the amount keeps it equal to the
  credit note's total.
- The view `invoice_balances` subtracts them, and stays the only definition of what is owed. Cash received never changes.
- An invoice settled only by credit is "Credited". If any of it was paid, it is "Paid".

**Numbers**
- Credit notes have their own counter per financial year, such as `CN/26-27/0001`.
- No two documents may share a number. If the business used `CN` for invoices this year, `CRN` or `CDN` is used. An
  invoice cannot be issued with a prefix that credit notes of the year already have.

**Permanent records**
- A credit note keeps its own copy of the seller, customer, invoice number, lines and taxes.
- Owners and Accountants issue. Only an Owner can void, with a reason. The number is not used again.
- Database triggers refuse any change except voiding once, and check at commit that the lines, taxes and total agree.
- Issuing and voiding lock the invoice first, as payments do. An idempotency key makes sending a form twice safe.
- An invoice with an active credit note cannot be voided.

## Alternatives

- **A negative invoice or payment:** simple, but it would change cash reports and mix two kinds of documents.
- **Returned quantities instead of amounts:** natural for returns, but not for a wrong price. It can be added later.
- **Calculating the tax of each credit by itself:** can leave a paisa that nobody can credit.

## Limits

- Refunds and credit on fully paid invoices are not supported. Reversing a payment only to credit it would be wrong,
  because the money was received.
- On a partly paid invoice, an amount before tax cannot always hit what is owed exactly, so a paisa can remain.
- GST law has conditions that FinGuard does not check, such as a deadline for reporting the credit note and the customer
  reversing input tax credit. These rules have changed several times. Ask an accountant.
- A void credit note is a product feature, not a statement of what the law permits.
