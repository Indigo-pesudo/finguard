# 7. Issuing and voiding invoices

- **Status:** accepted when the Phase 4B pull request is merged
- **Date:** 2026-12-27

## Context

Section 8 of the architecture describes issuing in one transaction, numbering and permanent copies. This
record covers the details, and which GST rules they follow.

**Source of the rules:** the CGST Rules, 2017 published by the Maharashtra GST department, "as on
09.10.2019". The central site could not be opened, so later amendments have not been checked. **An
accountant must confirm these rules before real use.**

## Decision

**Title of the document**

| Business | Lines | Title |
|---|---|---|
| Regular | all taxable | Tax invoice |
| Regular | none taxable | Bill of supply |
| Regular | both, customer without GSTIN | Invoice-cum-bill of supply (rule 46A) |
| Regular | both, customer with GSTIN | refused: use two invoices |
| Composition | any | Bill of supply, with the words from rule 5(1)(f) |
| Not registered | any | Invoice |

**Checks when issuing**
- The invoice date is not in the future, in Indian time. It is not before the latest issued invoice of the
  same financial year, even if that one is void. Numbers and dates therefore rise together.
- A registered business needs the customer's address if the customer has a GSTIN (rules 46(d) and 49(d)),
  or if the taxable value is ₹50,000 or more (rule 46(e)).
- The draft is calculated again. If any line, tax or total differs from the saved draft, nothing is issued
  and the user must save and check it again.

**Numbers**
- For example `INV/26-27/0001`: at most 16 characters (rule 46(b)). After 99,999 in a year, issuing stops.
- One counter row per business and financial year is locked until the transaction ends. A failure takes the
  number back, so there are no gaps.

**Permanent copies**
- Issuing copies the seller, customer, title and round-off setting into the invoice.
- Database triggers refuse any change to an issued invoice, its lines or its taxes. The only exception is
  marking it void.

**Voiding**
- Only an Owner can void, with a reason. The number and all details remain, and it cannot be undone.

**Printing**
- The browser prints the invoice page or saves it as a PDF. No PDF library is needed.

## Alternatives

- **Rules only in Java:** a mistake in later code could then change history without anyone noticing.
- **A PostgreSQL sequence for numbers:** faster, but it leaves gaps after failures.

## Limits

- HSN/SAC is optional, but rule 46(g) lists it. Which businesses may leave it out depends on notifications.
- The printed document says that reverse charge does not apply. Do not use FinGuard for such sales.
- Exports, separate delivery addresses, e-invoices, QR codes and digital signatures are not supported.
- Whether voiding is allowed for a given invoice is a legal question. Many corrections need a credit note,
  which FinGuard does not have yet.
- "Overdue" is not shown yet, because payments arrive in Phase 5.
