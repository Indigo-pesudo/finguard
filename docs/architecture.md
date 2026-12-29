# FinGuard: Architecture

This is the approved design for the whole project. Most of it is **not built yet**: see the README for current status. Changes to it are recorded in `docs/adr/`.

## 1. Product definition and MVP boundaries

FinGuard helps small Indian businesses issue invoices, track what they are owed, record expenses, and see cash problems early.

**MVP**
- Registration, login, multiple businesses per user, three roles
- Customers and vendors
- Invoices with line items and configurable taxes
- Full and partial payments
- Expenses with categories
- Dashboard, reports and audit log

**After the MVP, already planned:** Stage 1 anomaly detection, then Stage 2 cash-flow forecasting. They come later because both need reliable invoice, payment and expense data.

**Extensions, in order of priority:** credit notes and TDS first, then budgets, CSV import, debit notes, invoice-level discounts, PDF invoices, email and expense approvals.

**TDS:** tax that a customer deducts is recorded as entered, separately from cash. FinGuard does not calculate it ([decision record 16](adr/0016-tds.md)).

**Out of scope:** double-entry accounting, bank integrations, GST filing, e-invoicing, AI assistants, multiple currencies. None is needed to answer "who owes me, what did I spend, and will I run short?"

## 2. Roles, permissions and user journeys

**Permission matrix** (O = Owner, A = Accountant, V = Viewer)

*Business*
- View business details: O, A, V
- Edit business, GST, prefix or round-off settings: O
- Create or edit tax rates: O
- View members: O, A, V
- Add or remove members, change roles: O

*Contacts and invoices*
- View contacts and invoices: O, A, V
- Create, edit or import contacts: O, A
- Create, edit or delete draft invoices: O, A
- Issue invoices: O, A
- Void invoices, with a reason: O
- Issue credit notes: O, A. Void them, with a reason: O
- Record TDS that a customer deducted: O, A. Reverse it, with a reason: O

*Payments and expenses*
- View payments and expenses: O, A, V
- Record payments: O, A
- Reverse payments, with a reason: O
- Record or import expenses, edit unpaid expenses, mark expenses paid, manage expense categories: O, A
- Reopen a paid expense, with a mandatory reason and audit event: O
- Void an expense, with a mandatory reason and audit event: O

*Reports and insights*
- View dashboard, reports, alerts and forecasts: O, A, V
- Check for alerts now, dismiss alerts, enter cash balances, manage recurring expenses: O, A
- Change alert thresholds and budgets: O
- View audit log: O

A business must always keep at least one Owner. The backend enforces every rule; hiding a button in React is only for convenience.

**Main journeys**
1. Register, create a business, enter its state and GST status, add tax rates.
2. An Owner adds an already-registered user by email and chooses a role.
3. Add a customer, draft an invoice, review tax, issue it.
4. Record a part payment, see the balance fall, record the rest.
5. Record an unpaid expense, then mark it paid.
6. Switch business and see only that business's data.

## 3. System architecture and modules

Browser (React) → `/api` → Spring Boot → PostgreSQL

- `identity`: users, passwords, login
- `organization`: businesses, memberships, roles, access checks
- `contacts`: customers and vendors
- `invoicing`: invoices, tax calculation, numbering, payments
- `expenses`: expenses and categories
- `reporting`: read-only dashboard and report queries, in plain SQL on the tables of other modules ([decision record 10](adr/0010-dashboard-and-reports.md))
- `insights`: anomaly rules ([decision record 12](adr/0012-anomaly-alerts.md)), cash balances, and the cash forecast ([decision record 14](adr/0014-cash-forecast.md))
- `audit`: append-only change history
- `imports`: reads CSV files and saves each import once. `contacts` and `expenses` decide what a row means ([decision record 18](adr/0018-csv-import.md))
- `shared`: money rounding, errors, clock; kept very small

Payments live inside `invoicing` because a payment and an invoice balance must change together.

**Services inside `invoicing`, each with one job**
- `InvoiceCalculationService`: line amounts, discounts, invoice totals and round-off
- `TaxCalculationService`: chooses intra-state or inter-state components and calculates each tax
- `InvoiceNumberingService`: allocates the next number inside the caller's transaction
- `OutstandingBalanceService`: the only place that defines what is still owed
- `PaymentAllocationService`: validates how a payment is split across invoices

Two coordinating services use them: `InvoiceIssuanceService` runs the issue transaction, and `PaymentService` records and reverses payments.

### Decision: small financial services
- **Meaning:** each financial rule has one home. Coordinators decide the order of steps.
- **Why:** the same balance rule is used by payments, reports, alerts and forecasts.
- **Alternatives:** one large `InvoiceService`, or putting all rules in entity classes.
- **Trade-off:** more classes, but each is easy to test and explain.
- **Example:** the two calculators do not touch the database, so tax examples run as fast unit tests.
- **Learn first:** single responsibility, pure functions, transaction propagation.

### Decision: modular monolith
- **Meaning:** one application with clearly separated business areas.
- **Why:** one thing to run, debug and deploy, with order inside it.
- **Alternatives:** microservices, or one application organised only by technical layer.
- **Trade-off:** boundaries need discipline, and all modules deploy together.
- **Example:** `insights` asks `invoicing` for overdue invoices through its public service; it never touches its repositories.
- **Learn first:** packages and visibility, dependency injection, transactions.

## 4. Backend structure

```
backend/
  mvnw, mvnw.cmd, pom.xml
  src/main/java/com/finguard/
    identity/  organization/  contacts/
    invoicing/
      InvoicingService.java     public entry point for other modules
      internal/
        web/                    controllers, request/response objects
        domain/                 invoice rules, tax calculator
        persistence/            repositories
    expenses/  imports/  reporting/  insights/  audit/  shared/
  src/main/resources/db/migration/
  src/test/java/com/finguard/
```

Requests flow controller → service → repository. Services own business rules and transactions. Simple modules can use fewer packages.

### Decision: Spring Data JPA
- **Meaning:** Java objects are mapped to database rows.
- **Why:** less repetitive code for creating and editing records.
- **Alternatives:** `JdbcClient` or jOOQ, which give more direct SQL control.
- **Trade-off:** hidden queries can be slow, so we inspect the SQL and use plain SQL for reports.
- **Example:** JPA saves an invoice and its lines; SQL calculates monthly totals.
- **Learn first:** SQL joins, entities, lazy loading, the N+1 query problem.

## 5. Frontend structure

```
frontend/src/
  app/          routes, providers, layout
  features/     auth, organizations, contacts, invoices,
                payments, expenses, reports, insights
  components/   shared interface pieces
  lib/          API client, money and date formatting
  api/          generated API types
```

### Decision: organise by feature, with TanStack Query for server data
- **Meaning:** everything for invoices sits together, and one library manages data fetched from the API.
- **Why:** changes stay local, and caching and loading states are handled consistently.
- **Alternatives:** folders by file type; manual `fetch`; Redux.
- **Trade-off:** you must learn when cached data becomes stale.
- **Example:** recording a payment refreshes that invoice and the dashboard. Cache keys include the business ID, and the cache is cleared on logout.
- **Learn first:** components, hooks, TypeScript types, promises.

The interface may preview totals, but the backend's calculation is always final.

## 6. Database schema

**Global tables:** `users` and login sessions. Every table below is organization-owned and has a required `organization_id`, including child tables.

**Access and setup**
- `organizations`: the tenant itself; legal name, address, state code, GST status, optional GSTIN, invoice prefix, round-off setting
- `memberships`: user and role
- `contacts`: name, customer and/or vendor flag, optional GSTIN, state, optional address, archived time ([decision record 5](adr/0005-contacts-and-generated-types.md))
- `tax_rates`: name, treatment (taxable, nil-rated, exempt), effective dates, retired time ([decision record 6](adr/0006-tax-rates-and-draft-invoices.md))
- `tax_rate_components`: intra-state or inter-state, tax type, percentage

**Invoicing**
- `invoice_sequences`: financial year, last number, last invoice date ([decision record 7](adr/0007-issuing-invoices.md))
- `invoices`: customer, status, number, dates, place of supply, snapshots, totals, round-off, version, void details
- `invoice_lines`: description, HSN/SAC, quantity, optional unit, unit price, gross, discount, taxable amount, tax treatment
- `invoice_line_taxes`: tax type, rate, taxable amount, tax amount

**Payments**
- `payments`: customer, date, cash amount, method, reference, idempotency key, request hash
- `payment_allocations`: payment, invoice, customer, amount
- `payment_reversals`: payment, reason, who, when
- `invoice_balances` (a view): received, deducted (TDS), credited and still owed per issued invoice ([decision record 8](adr/0008-payments.md))

**Credit notes** ([decision record 15](adr/0015-credit-notes.md))
- `credit_note_sequences`: financial year, last number, last date
- `credit_notes`: customer, invoice, number, date, reason, snapshots, totals, round-off, idempotency key, request hash, void details
- `credit_note_lines`: invoice line, description, tax treatment, amount before tax, tax
- `credit_note_line_taxes`: tax type, rate, tax amount
- `settlement_adjustments`: invoice, customer, kind, credit note or TDS deduction, amount

**TDS** ([decision record 16](adr/0016-tds.md))
- `tds_deductions`: customer, invoice, date, amount, payment if entered with one, otherwise idempotency key and request hash, reversal details

**Expenses and history**
- `expense_categories`: name, archived date. Every business starts with 12 ([decision record 9](adr/0009-expenses.md))
- `budgets`: category, first month, monthly limit, or none from that month on ([decision record 17](adr/0017-budgets.md))
- `expenses`: vendor, category, amount, expense date, due date, version, void details, and the recurring expense and month it is the bill of
- `recurring_expenses`: vendor, category, expected amount, frequency, first due date, last day, version ([decision record 13](adr/0013-recurring-expenses-and-cash-balances.md))
- `expense_payments`: expense, amount, paid date, method, reference, who recorded it, and reversal details (when, who, reason)
- `audit_events`: who, when, action, record, before/after summary

**Imports**
- `imports`: kind, idempotency key and request hash, rows added and left out, who and when. The file is not kept ([decision record 18](adr/0018-csv-import.md))

**Alerts**
- `alert_settings`: one row per business with its thresholds, their version and the last check
- `anomaly_alerts`: rule, fingerprint, record, evidence, status, and who dismissed it ([decision record 12](adr/0012-anomaly-alerts.md))

**Forecasting**
- `cash_balance_snapshots`: date, amount, who entered it and when. Never changed ([decision record 13](adr/0013-recurring-expenses-and-cash-balances.md))

**Relationships:** users and businesses are many-to-many through memberships. An invoice has many lines, and each line has many tax rows. Payments and invoices are many-to-many through allocations. An expense can have several expense payments over time, but only one active.

**Composite foreign keys**

PostgreSQL only allows a foreign key to target columns covered by a matching primary key or unique constraint. The constraints on parent tables must therefore exist first.

*Business-level links* need `UNIQUE (organization_id, id)` on each parent: `contacts`, `tax_rates`, `invoices`, `invoice_lines`, `payments`, `expense_categories`, `expenses` and `recurring_expenses`. They protect:
- invoice and payment → customer
- line → invoice, and line tax → line
- component → rate
- payment reversal → payment
- expense → vendor, category and recurring expense
- recurring expense → vendor and category
- expense payment → expense

*Customer-level links* need an additional constraint on both `payments` and `invoices`, because `UNIQUE (organization_id, id)` does not match a three-column target:

```sql
-- 1. On the parent tables, where customer_id is NOT NULL
ALTER TABLE invoices ADD CONSTRAINT uq_invoices_org_customer_id
  UNIQUE (organization_id, customer_id, id);
ALTER TABLE payments ADD CONSTRAINT uq_payments_org_customer_id
  UNIQUE (organization_id, customer_id, id);

-- 2. Then on payment_allocations, where all four columns are NOT NULL
FOREIGN KEY (organization_id, customer_id, payment_id)
  REFERENCES payments (organization_id, customer_id, id),
FOREIGN KEY (organization_id, customer_id, invoice_id)
  REFERENCES invoices (organization_id, customer_id, id)
```

- Both foreign keys share the allocation's one `organization_id` and one `customer_id`. The payment and invoice must therefore belong to the same business **and** customer.
- `id` is already unique, so the extra constraints do not restrict data. They exist to be valid foreign-key targets.
- `NOT NULL` matters because PostgreSQL skips a composite foreign-key check when any of its columns is null. Drafts therefore also need a customer.
- Financial foreign keys never cascade deletes.
- The database checks that a contact exists in the business; the service checks that it is marked as a customer or vendor.

**Uniqueness**
- `memberships (organization_id, user_id)`
- `invoice_sequences (organization_id, financial_year)`
- `invoices (organization_id, invoice_number)`, ignoring drafts without a number
- `invoices (organization_id, financial_year, sequence_number)`
- `payments`, `credit_notes` and `tds_deductions`: `(organization_id, idempotency_key)`
- `credit_notes (organization_id, credit_note_number)` and `(organization_id, financial_year, sequence_number)`
- `settlement_adjustments (credit_note_id)` and `(tds_deduction_id)`, so each settles an invoice once
- `tds_deductions (payment_id, invoice_id)`
- `payment_allocations (organization_id, payment_id, invoice_id)`
- `anomaly_alerts (organization_id, fingerprint)`, so checking again never repeats an alert
- `payment_reversals (organization_id, payment_id)`, so a payment is reversed at most once
- `expense_payments (organization_id, expense_id)` where not reversed, so an expense has at most one active payment
- `expenses (recurring_expense_id, recurring_period)` where not void, so a month has at most one bill
- `invoices` and `payments`: `(organization_id, customer_id, id)`, as foreign-key targets

**Check constraints**
- Payment, allocation, expense and expense payment amounts are above zero; discounts lie between zero and gross.
- Issued and void invoices must have a number and issue time; drafts must not.
- Void and reversal details are all present or all absent, and the reason cannot be blank.
- Every expense payment must have a paid date.

**What constraints cannot do:** a simple constraint cannot compare a sum of allocations with a payment or invoice total. `PaymentAllocationService` enforces those limits under row locks, and concurrency tests prove it. Similarly, `ExpenseService` locks the expense and checks that its payment equals the full amount.

**Conventions:** Flyway owns the schema and Hibernate only validates it. Timestamps are UTC, business dates are plain dates, and "today" uses Asia/Kolkata.

**Database roles:** Flyway and the application connect with different, non-superuser roles. The application can change rows but not tables. See [decision record 2](adr/0002-database-roles.md).

### Decision: shared tables for all businesses
- **Meaning:** all businesses share tables, and every business-owned row carries `organization_id`.
- **Why:** simple migrations, and it suits users with several businesses.
- **Alternatives:** a schema or database per business.
- **Trade-off:** one forgotten filter could leak data, so protection has several layers (section 9). Composite keys add extra columns and indexes.
- **Example:** the database rejects a FinGuard invoice in Business A that points to Business B's customer.
- **Learn first:** foreign keys, composite keys, unique constraints, indexes.

## 7. Invoice, payment and expense lifecycles

### Invoice status
**Stored:** `DRAFT` → `ISSUED` → `VOID`
- Drafts can be edited or deleted. Issued invoices cannot be edited.
- Only an Owner can void, with a reason. The invoice must have no active payments, TDS or credit notes. Its number and details remain.
- Voiding is a product feature, not a statement of what GST law permits. Many real corrections need a credit note.

**Calculated, not stored:** unpaid, partly paid, paid, credited, overdue. A stored "overdue" would be wrong at midnight until something updated it.

### Issuing an invoice: one transaction
1. Check membership and role, then lock the invoice. It must be a draft and match the version the user reviewed.
2. Validate the customer, lines, tax setup and place of supply.
3. Recalculate everything. If the total differs from the one the user reviewed, stop and ask them to review again.
4. Save the seller, customer, line and tax snapshots.
5. Lock the counter for the financial year and assign the next number.
6. Change the status to `ISSUED`.
7. Write the audit event and commit.

If any step fails, everything rolls back, including the number. A second click finds an issued invoice and gets a conflict response, not a second number.

### Decision: issue in one transaction
- **Meaning:** all seven steps succeed together or none do.
- **Why:** a number without an invoice, or an invoice without an audit record, would damage trust.
- **Alternatives:** separate steps with later repair, or a PostgreSQL sequence for numbers.
- **Trade-off:** two people issuing in the same business briefly wait. A PostgreSQL sequence avoids waiting but leaves gaps after failures.
- **Example:** the audit insert fails, so INV/26-27/0005 is released and used by the next successful invoice.
- **Learn first:** commit and rollback, row locks, isolation levels.

### Payments and settlement
**Cash is separate from other settlement**
- `payments.amount` always means cash actually received.
- Outstanding = invoice total − active cash allocations − active settlement adjustments.
- Credit notes are adjustments in their own table, never payments, so cash reports and forecasts stay correct ([decision record 15](adr/0015-credit-notes.md)). TDS works the same way ([decision record 16](adr/0016-tds.md)).
- TDS entered with a payment is reversed with it. TDS entered alone is reversed alone.
- The view `invoice_balances` is the only place that adds these up.

**Recording a payment, in one transaction**
1. Check role and look up the idempotency key.
2. Lock the affected invoices in ID order, which avoids deadlocks.
3. Check that each is issued and belongs to the same business and customer as the payment. This gives a clear error; the composite foreign keys in section 6 are the final guard.
4. Check that each allocation is no more than its invoice's outstanding balance.
5. Check that allocations add up exactly to the payment. This also stops them exceeding it, and keeps advances outside the MVP.
6. Save the payment, its allocations (each carrying the payment's business and customer IDs) and the audit event.

**Duplicate submissions**
- The browser creates one key per payment form and reuses it when retrying.
- Same key and same content: return the original payment without creating another.
- Same key and different content: reject with 409.
- Two identical requests at once: the unique constraint allows one. The other rolls back, reads the saved payment in a new transaction and returns it.
- A failed payment saves nothing, so its key can be retried.
- A key belonging to a reversed payment returns that reversed payment. Recording it again needs a new form and key.

**Reversing a payment**
- Owner only, with a reason, and always for the full payment.
- FinGuard locks the payment and its invoices, adds a `payment_reversals` row and an audit event, and leaves the original payment and allocations unchanged.
- Allocations of a reversed payment stop counting, so invoice balances rise again.
- A reversal means the payment was recorded wrongly or failed. Report totals exclude it, so an earlier report can change. The cash report lists it under **Corrections** with its original date, amount and reason. Customer refunds are a separate, future feature.

### Decision: exact money and locked payments
- **Meaning:** `BigDecimal` in Java, `NUMERIC(14,2)` for amounts, and `NUMERIC(14,4)` for unit prices. The API sends money as strings.
- **Why:** floating point cannot represent many decimal amounts exactly.
- **Alternatives:** store whole paise as integers; use optimistic locking and retry.
- **Trade-off:** `BigDecimal` is wordier, and locks make simultaneous payments wait briefly.
- **Example:** two people each record ₹800 against a ₹1,000 invoice. The second waits, sees ₹200 left, and is rejected.
- **Learn first:** `BigDecimal` scale and `compareTo`, row locks, idempotency.

### Expenses
**Status is calculated:** `VOID` if voided, `PAID` if there is an active expense payment, otherwise `UNPAID`. It is shown and filterable, but not stored twice.

- Every expense has an expense date and a due date, which defaults to the expense date. "Overdue" is calculated from it.
- Marking it paid adds one `expense_payments` row for the **full amount**. Partial expense payments are outside the MVP.
- Recording an already-paid expense creates the expense and its payment in one transaction.
- Unpaid expenses can be edited; the audit event keeps the before and after values. Paid expenses cannot be edited, but the recurring expense they belong to can be changed.
- Actions lock the expense, so marking paid, editing, reopening and voiding cannot conflict.

**Reopening a paid expense (Owner only)**
1. Require a reason and lock the expense.
2. Fill in the reversal details on the active expense payment. Its original amount, paid date, method and reference never change.
3. Write an `EXPENSE_REOPENED` audit event with the original paid date, amount, reason and Owner.
4. Commit together. The expense is now unpaid and can be corrected.

Marking it paid again adds a **new** row. The earlier row remains visible in the expense's payment history.

**Effect on reports:** reopening means the payment was recorded wrongly or failed. Cash totals exclude the reversed row and include its replacement on the replacement's date. The original stays listed under **Corrections**, so a changed total is always explained. A vendor refund is different: the original payment really happened, so reopening must not be used. Vendor refunds are a future feature.

**Voiding an expense (Owner only)**
- Requires a reason and writes an `EXPENSE_VOIDED` audit event in the same transaction.
- A paid expense must be reopened first, giving two explicit audit events.
- The expense and payment history remain, but totals exclude the expense. Voiding is final, and expenses are never deleted.

**Example:** a ₹12,000 repair is marked paid on 5 December, but the bank shows 8 December.
- The Owner reopens it with the reason "Wrong payment date".
- The 5 December row stays, marked as reversed. A new row records ₹12,000 on 8 December.
- Cash totals count ₹12,000 once, on 8 December. Corrections shows the 5 December entry.

Reports label their basis clearly: spending uses the expense date; cash movement uses the paid date.

### Decision: keep expense payments as separate records
- **Meaning:** the bill and the act of paying it are different facts, stored in different tables.
- **Why:** a single paid date on the expense would be overwritten by a correction.
- **Alternatives:** a paid date on the expense with only the audit log as history; or opposite-sign correction entries, as in full accounting.
- **Trade-off:** one more table and join, but no lost history. Reversal details sit on the row itself, unlike customer payments, so a unique index can guarantee one active payment.
- **Example:** the repair bill above has two payment rows, only one active.
- **Learn first:** one-to-many relationships, partial unique indexes, append-only history.

## 8. India-specific tax design

**GST status per business:** unregistered, regular or composition. Unregistered and composition businesses cannot add GST to invoices in FinGuard.

**Choosing tax for regular domestic sales**
- Seller state equals place of supply: use the intra-state components, CGST + SGST (or UTGST where applicable).
- Otherwise: use the inter-state component, IGST.
- Place of supply defaults from the customer's state but remains editable, because the correct answer depends on the transaction.

Rates are data entered by the business, never constants in code. Exports, SEZ supplies, reverse charge and cess are not supported in the MVP.

**Prices are tax-exclusive.** Unit prices never include GST; tax is added on top. Tax-inclusive pricing is outside the MVP.

**Calculation order for each line**
1. Gross = quantity × unit price, rounded to 2 decimals.
2. Discount = a fixed amount, or gross × percentage rounded to 2 decimals. It cannot exceed gross.
3. Taxable amount = gross − discount.
4. Each tax component = taxable amount × its rate, rounded to 2 decimals separately.
5. Line total = taxable amount + taxes.

**Invoice totals** are sums of the already-rounded line values; tax is never recalculated from the invoice total.

**Discounts are line-level only in the MVP.** Invoice-level discounts are deferred because they need rules for sharing the discount across lines with different tax rates.

**Round-off** is off by default. When enabled, the total is rounded to the nearest rupee, and the difference is stored in `round_off_amount`, which may be negative. It does not change taxable or tax amounts.

All rounding uses `HALF_UP`, in one backend class.

**Example with illustrative rates**
- 3 × ₹333.33 = ₹999.99 gross
- 10% discount = ₹99.999 → ₹100.00, leaving ₹899.99 taxable
- CGST at 9% = ₹80.9991 → ₹81.00; SGST is the same
- Total = ₹1,061.99; with round-off enabled, +₹0.01 gives ₹1,062.00

**Invoice numbers** are assigned only at issue, per business and financial year (April–March, from the invoice date), for example `INV/26-27/0001`. The prefix is limited to 4 characters so the number stays within 16. The locked counter prevents duplicates, and unique constraints are the final guard.

**Validation:** check GSTIN format, checksum and state code. This does not prove that a GSTIN is active.

### Decision: snapshot everything relevant at issue
- **Meaning:** the invoice keeps its own copy of what was true when it was issued.
- **Why:** later changes to a customer, business or rate must not alter history.
- **Alternatives:** link to current settings, or version every customer and rate.
- **Trade-off:** some deliberate duplication.
- **Example:** a rate changes in July. A June invoice still shows the June rate and tax.
- **Learn first:** normalisation and when to break it, immutability, basic GST terms.

**Saved in the snapshot**
- **Seller:** legal name, address, state code, GST status, GSTIN
- **Customer:** name, billing address, state code, GSTIN
- **Invoice:** place of supply, intra-state or inter-state result, dates, round-off setting and amount, all totals
- **Each line:** description, HSN/SAC, quantity, unit price, discount type, value and amount, tax treatment, taxable amount
- **Each tax:** rate name, tax type, percentage, taxable amount, tax amount

Links to the original customer and rate remain for navigation only. Issued invoices are displayed from the snapshot.

**Boundary:** this is *GST-aware invoicing*, not GST compliance. FinGuard does not file returns, register e-invoices, generate IRNs or QR codes, or guarantee an invoice is legally sufficient. The README and app will say so. An accountant should review the rules before any real use.

## 9. Authentication and authorization

### Decision: server-side sessions instead of JWT
- **Meaning:** the server remembers the login; the browser holds only a random session ID in a cookie.
- **Why:** one frontend and one backend gain little from JWT. Sessions give immediate logout and need no refresh-token logic.
- **Alternatives:** JWT with refresh tokens, or an external provider such as Keycloak.
- **Trade-off:** the server stores sessions, and cookies require CSRF protection. JWT could suit a future mobile or third-party client.
- **Example:** an Owner removes an Accountant, whose next request to that business fails.
- **Learn first:** cookies, hashing versus encryption, CSRF, XSS, 401 versus 403.

**Setup**
- Cookie flags: `HttpOnly`, `SameSite=Lax`, and `Secure` when served over HTTPS
- New session ID after login, Spring Security CSRF tokens, strong password hashing, login rate limiting
- Sessions stored in PostgreSQL through Spring Session JDBC, so restarts do not log everyone out
- Exact limits and settings are in [decision record 3](adr/0003-login-and-sessions.md)

**Preventing cross-business access**
1. The business ID is in the URL, and the backend checks membership and role on every request.
2. Repository methods always require it, such as `findByIdAndOrganizationId`.
3. Composite foreign keys block cross-business links.
4. A record from another business returns 404, so its existence is not revealed.

[Decision record 4](adr/0004-business-access-and-audit.md) explains how these checks are enforced.

PostgreSQL row-level security is a possible extra layer later; it adds connection and debugging complexity now.

## 10. API design

Base path: `/api/v1`

- `POST /auth/register`, `/auth/login`, `/auth/logout`; `GET /auth/me`
- `GET, POST /organizations`
- `GET, PUT /organizations/{orgId}` (`PUT` is Owner only and sends the version it is based on)
- `GET, POST /organizations/{orgId}/members`; `PUT, DELETE /organizations/{orgId}/members/{userId}` (changes are Owner only)
- `GET, POST /organizations/{orgId}/contacts?search=&type=CUSTOMER&archived=false&page=0`
- `GET, PUT /organizations/{orgId}/contacts/{id}` (`PUT` sends the version it is based on)
- `POST /organizations/{orgId}/contacts/{id}/archive`, `/restore`
- `GET /organizations/{orgId}/contacts/import/template`; `POST /organizations/{orgId}/contacts/import/check` and `/contacts/import` (send a file; the last one requires `Idempotency-Key`). The same three exist under `/expenses`
- `GET /states` (names and GST codes for forms)
- `GET, POST /organizations/{orgId}/tax-rates`; `POST /organizations/{orgId}/tax-rates/{id}/retire` (changes are Owner only)
- `GET /organizations/{orgId}/invoices?status=OVERDUE&customerId=&page=0`
- `POST /organizations/{orgId}/invoices`
- `GET, PUT, DELETE /organizations/{orgId}/invoices/{id}` (changes are for drafts only, and send the version they are based on)
- `POST /organizations/{orgId}/invoices/{id}/issue` (sends reviewed version and total)
- `POST /organizations/{orgId}/invoices/{id}/void` (Owner, requires reason)
- `GET /organizations/{orgId}/payments?invoiceId=&page=0`; `GET /organizations/{orgId}/payments/{id}`
- `POST /organizations/{orgId}/payments` (requires `Idempotency-Key`)
- `POST /organizations/{orgId}/payments/{id}/reverse` (Owner, requires reason)
- `GET, POST /organizations/{orgId}/expense-categories`; `POST /organizations/{orgId}/expense-categories/{id}/archive`, `/restore`
- `GET /organizations/{orgId}/expenses?status=OVERDUE&page=0`; `POST /organizations/{orgId}/expenses` (requires `Idempotency-Key`)
- `GET, PUT /organizations/{orgId}/expenses/{id}` (`PUT` is for unpaid expenses only, and sends the version it is based on)
- `POST /organizations/{orgId}/expenses/{id}/mark-paid`
- `POST /organizations/{orgId}/expenses/{id}/reopen` (Owner, requires reason)
- `POST /organizations/{orgId}/expenses/{id}/void` (Owner, requires reason)
- `GET /organizations/{orgId}/budgets?month=2026-12-01`; `PUT /organizations/{orgId}/budgets/{categoryId}` (Owner)
- `GET /organizations/{orgId}/reports/summary`, `/spending` and `/corrections`, each with `?from=2026-12-01&to=2026-12-31` (`/corrections` also with `&page=0`)
- `GET /organizations/{orgId}/reports/receivables-aging` (always as of today)
- `GET /organizations/{orgId}/alerts?status=OPEN&page=0`; `POST /organizations/{orgId}/alerts/check`
- `POST /organizations/{orgId}/alerts/{id}/dismiss`
- `GET, PUT /organizations/{orgId}/alerts/limits` (`PUT` is Owner only and sends the version it is based on)
- `GET /organizations/{orgId}/audit-events` (Owner)

Example payment:

```json
{
  "customerId": "…",
  "paidOn": "2026-12-26",
  "amount": "5000.00",
  "method": "UPI",
  "reference": null,
  "allocations": [{ "invoiceId": "…", "amount": "5000.00" }]
}
```

**Validation:** request format is checked at the controller, business rules in the service, and final guarantees in database constraints.

**Errors** use Problem Details with a stable code: 400 invalid input, 401 not logged in, 403 role not allowed or CSRF token invalid, 404 not found, 409 conflict, 422 business rule broken, 429 too many attempts. Internal details are never returned.

### Decision: REST with explicit actions
- **Meaning:** URLs name business records; special operations get named actions.
- **Why:** issuing is more than changing a status field.
- **Alternatives:** GraphQL, or a generic status update.
- **Trade-off:** slightly more endpoints, but clearer permissions and tests.
- **Example:** `/issue` validates, numbers, freezes and audits.
- **Learn first:** HTTP methods, status codes, JSON, DTOs.

### Decision: audit in the same transaction
- **Meaning:** a change and its audit event are saved together or not at all.
- **Why:** otherwise history can have gaps.
- **Alternatives:** database triggers, Hibernate Envers, asynchronous events.
- **Trade-off:** services must record events explicitly, but the messages are meaningful.
- **Example:** "Asha voided INV/26-27/0004: wrong customer."
- **Learn first:** transactions and rollback.

Passwords, session IDs and full request bodies are never logged.

## 11. Anomaly detection and forecasting

### Stage 1: explainable rules
Defaults below are starting points, adjustable per business.

- **Large expense:** over 2× the category median and well outside its usual spread (median absolute deviation). Needs 8 earlier expenses.
- **Spending increase:** a completed month is 50% above the median of the previous 3–6 months, and above a minimum rupee amount.
- **Overdue invoice:** due date has passed and a balance remains.
- **Repeated delay:** at least 3 of a customer's last 5 paid invoices were over 7 days late.
- **Possible duplicate expense:** same vendor and amount within 3 days.
- **Budget:** a category reached 80% of its monthly limit, or went over it ([decision record 17](adr/0017-budgets.md)).

Each alert stores its rule, evidence and comparison value. A unique fingerprint prevents repeats, and users can dismiss alerts. Checks run daily and on demand. [Decision record 12](adr/0012-anomaly-alerts.md) gives the exact limits.

**Example:** "₹42,000 is 3.5× your usual ₹12,000 Travel expense, based on 14 expenses."

### Stage 2: 13-week cash forecast

[Decision record 14](adr/0014-cash-forecast.md) gives the exact rules.

**Starting cash:** the user enters a closing balance and date. FinGuard adds active customer payments and subtracts active expense payments dated after it. Without a balance, it shows only net movement, not a cash position.

**Incoming**
- Open invoice balances are expected on the due date plus that customer's median delay.
- With under 3 paid invoices, use the business median; failing that, the due date.
- Already-overdue invoices are listed separately as uncertain and excluded from the projected position.

**Outgoing, in three separate groups**
1. **Known unpaid expenses:** actual recorded bills, on their due dates. Overdue bills are assumed payable in the first week.
2. **Recurring expenses:** schedules the user confirms, such as monthly rent, with an amount and next due date.
3. **Estimated variable expenses:** typical remaining spending by category, from the median of the last 3–6 complete months of active expense payments.

**Preventing double counting**
- An expense can link to one recurring schedule and one due period. A unique constraint allows one non-void expense per period. If it exists, paid or unpaid, that period's scheduled amount is skipped.
- Expenses linked to a schedule are excluded from the variable history. When a schedule is created, the user confirms which past expenses belong to it.
- For each category and month: variable estimate = typical spending − non-recurring expenses already paid or due that month, never below zero.

**Example**
- Rent of ₹25,000 is scheduled, and January's bill is already recorded. The bill counts once; the schedule is skipped.
- Utilities typically cost ₹10,000 a month. ₹3,000 is paid and a ₹4,000 bill is due, so only ₹3,000 more is estimated.

**Position:** previous balance + expected incoming − all three outgoing groups. Each group is shown separately. A second scenario shows customers paying later.

**Assumptions shown to the user**
- Customers keep paying with similar delays, and typical spending continues.
- Expenses are paid in full on their due dates.
- New sales not yet invoiced are excluded, so later weeks may look pessimistic.

**Limitations**
- With under 3 complete months of history, variable estimates are omitted and this is stated.
- It does not predict seasonality, one-off purchases, loans, owner withdrawals or tax payments unless entered as expenses.
- TDS that customers have not deducted yet can make expected receipts too high.
- It is a planning aid, not financial advice.

### Decision: medians and simple rules before advanced models
- **Meaning:** use typical past behaviour rather than a trained model.
- **Why:** it works on little data and can be explained.
- **Alternatives:** averages, exponential smoothing, ARIMA, machine learning.
- **Trade-off:** it misses seasonality and sudden change.
- **Example:** one ₹2 lakh equipment purchase barely moves a median but distorts an average.
- **Learn first:** median, spread, outliers, time series, backtesting.

Consider exponential smoothing only if it beats this baseline in backtests. Consider seasonality only with about 24 months of data.

**Testing:** fixed-clock tests just below, at and above each threshold; made-up datasets with known anomalies; and backtests that hide later data, forecast it, then measure the error. Results on synthetic data prove correctness, not real-world accuracy.

## 12. Testing strategy

- **Unit:** tax, rounding, status rules, anomaly rules, forecasts
- **Integration:** API, security and migrations against real PostgreSQL
- **Frontend:** forms, permissions, loading and error states
- **End-to-end:** a few core journeys in Playwright

**Multi-business security tests**
- Create businesses A and B. For every endpoint, use A's user with B's business ID, then A's business ID with B's record ID.
- Cover reads, lists, updates, actions, reports and nested IDs such as a payment allocated to B's invoice.
- Test every role, a removed member, and direct database attempts to link A and B.
- Fail the build if a new business endpoint is missing from the access-test list.

**Financial tests**
- Calculation: discounts, rounding boundaries, each tax type, round-off on and off
- Issuing: force a failure at each step and confirm nothing is saved; issue simultaneously and confirm unique numbers
- Payments: over-allocation, simultaneous payments, and payment racing with void
- Composite keys: insert allocations directly into the database with another business's or another customer's invoice, and confirm both are rejected
- Idempotency: same key with same content, different content, and two requests at once
- Reversals: originals unchanged, balance restored, second reversal rejected
- Snapshots: edit the customer, seller and rate, then confirm the issued invoice is unchanged
- Expenses: full-amount payment only, two simultaneous mark-paid requests, and voiding a paid expense rejected
- Expense corrections: the original date and amount are unchanged after reopening, cash is counted once after re-payment, Corrections shows the original, blank reasons are rejected, and a failed audit write rolls everything back
- Forecasts: a bill, its schedule and its history are never counted twice

**Permission tests** run every action in the section 2 matrix as Owner, Accountant and Viewer.

### Decision: Testcontainers
- **Meaning:** tests start a temporary PostgreSQL in Docker.
- **Why:** locks, constraints and `NUMERIC` behave as they do in the real app.
- **Alternatives:** H2, or a shared test database.
- **Trade-off:** slower tests, and Docker must be running.
- **Example:** it proves that two simultaneous payments cannot overpay an invoice.
- **Learn first:** JUnit, mocks versus real dependencies, test isolation.

## 13. Docker development and versions

- **Daily work:** PostgreSQL in Docker; Spring Boot on port 8080 and Vite on 5173 run directly on Windows. Vite forwards `/api` to the backend.
- **Full demo:** Nginx, backend and PostgreSQL all run through `compose.demo.yaml` ([decision record 11](adr/0011-demo-and-browser-tests.md)).
- PostgreSQL uses a named volume, a health check and a port bound to `127.0.0.1`.
- The backend also listens only on `127.0.0.1`. The Docker demo sets `SERVER_ADDRESS=0.0.0.0` inside its container.
- Keep the project on the Windows drive while its tools run on Windows. Move it into WSL only if the tools move too.

### Decision: only the database in Docker each day
- **Meaning:** containerise the part that is awkward to install.
- **Why:** faster reloads and easier debugging.
- **Alternatives:** everything in containers, or PostgreSQL installed on Windows.
- **Trade-off:** daily setup differs from the demo, so CI also builds the images.
- **Example:** the backend uses `localhost:5432` daily but `postgres:5432` inside Compose.
- **Learn first:** images, containers, ports, volumes, networks.

**Versions** were verified with real builds in Phase 0 and are locked: Java 25, Spring Boot 4.2.1, PostgreSQL 18.7, React 19.3.1, Vite 8.4.6 and TypeScript 5.9.3. [Decision record 1](adr/0001-technology-versions.md) gives the reasons and the update procedure.

**When dependencies arrive**
- **Phase 0:** Spring Data JPA, Flyway, Testcontainers, Spring Boot Actuator (health check only), React Router, TanStack Query
- **Phase 1:** Spring Security, Spring Session JDBC, Spring Boot Validation
- **Phase 2:** Spring Modulith, for boundary tests only
- **Phase 3:** OpenAPI types (`openapi-typescript`, and `springdoc-openapi` for tests only)
- **Phase 4:** React Hook Form, Zod
- **Phase 7:** Playwright

Essential: JPA, Flyway, Spring Security and Testcontainers. The others are useful but replaceable.

## 14. GitHub Actions and public repository

**Repository contents:** README with screenshots and limitations, `docs/architecture.md`, `docs/adr/`, `.env.example`, a licence, and the Maven Wrapper.

**Checks on each pull request**
- Backend: compile, tests, migrations, module boundaries
- Frontend: lint, type-check, tests, build
- End-to-end: build the demo images, then the core journeys in Chromium
- Security: Dependabot, dependency review, CodeQL, secret scanning with push protection

**Workflow:** protected `main`, short branches, small pull requests, and messages such as `feat: issue invoice with tax snapshot`.

**Keeping secrets out of Git**
1. Commit `.gitignore` before anything else, covering `.env` and local settings.
2. Commit `.env.example` with placeholders only.
3. Read real values from environment variables; use GitHub Secrets if CI needs any.
4. If a secret is ever pushed, replace it immediately. Deleting the file does not remove it from history.

Use invented demo data only. Set a GitHub `noreply` commit email first, because commit emails are public.

### Decision: one repository with automated checks
- **Meaning:** backend and frontend live together and are checked before merging.
- **Why:** one pull request can safely change both sides.
- **Alternatives:** two repositories, or manual checks.
- **Trade-off:** CI configuration is slightly larger.
- **Example:** renaming an invoice field fails the frontend type-check until the screen is fixed.
- **Learn first:** branches, pull requests, YAML, environment variables.

## 15. Development phases

Each phase includes backend, screens, tests and any decision records.

- **0. Foundation:** repository, skeletons, database, CI. *Done when* a fresh clone runs from the README and CI passes.
- **1. Identity:** register, login, logout. *Done when* session, CSRF and rate-limit tests pass.
- **2. Businesses:** memberships, roles, switching, audit. *Done when* the two-business test suite passes.
- **3. Contacts:** customers and vendors. *Done when* one full feature sets the pattern for the rest.
- **4. Invoicing:** tax setup, drafts, issue, void. *Done when* tax examples, numbering, issue-rollback and snapshot tests pass.
- **5. Payments:** partial payments and reversals. *Done when* allocation, idempotency, reversal and simultaneous-payment tests pass.
- **6. Expenses and reports:** paid and unpaid expenses, corrections, dashboard. *Done when* figures match a hand-calculated dataset and reopen, re-pay and void history tests pass.
- **7. MVP release:** Playwright, full Docker demo, documentation. *Done when* a stranger can run it and complete the core journeys. Public deployment is reconsidered afterwards.
- **8. Anomaly detection:** *Done when* every rule has threshold tests and a clear explanation.
- **9. Forecasting:** recurring schedules, cash balance, projection. *Done when* backtests run, double-counting tests pass and limited history is handled honestly.
- **10. Credit notes:** the first major financial extension, with settlement adjustments. *Done when* credits match examples worked out by hand to the paisa, and credits and payments together can never exceed an invoice.
- **11. TDS deducted by customers:** recorded with a payment or alone. *Done when* examples worked out by hand match to the paisa, cash, TDS and credits together never exceed an invoice, and cash totals leave TDS out.
- **12. Budgets:** a monthly limit per expense category, with alerts. *Done when* limits, spending and percentages match examples worked out by hand, and an alert appears once.
- **13. CSV import:** contacts and expenses from a template, checked before saving. *Done when* wrong rows, duplicates, unusual files and sending twice are tested, and a failed import saves nothing.

Phases run in order, except that expenses can be built any time after Phase 3. Forecasting depends on Phases 5 and 6.

## 16. Main risks

- **Data leaking between businesses:** layered checks and the two-business test suite.
- **Incorrect money or tax:** one calculator, hand-checked examples, database constraints.
- **Implied GST compliance:** visible limitations and no compliance claims.
- **TDS shortfalls misread as late payment:** the invoice stays overdue until its TDS is recorded, and the app says so beside balances and alerts.
- **Scope growth:** new ideas go to the extensions list until Phase 7 is finished.
- **Outdated tutorials:** many target Spring Boot 3; use the Boot 4 documentation.
- **Misleading forecasts:** show assumptions, uncertainty and missing data.
- **Public exposure:** push protection, invented data and no real customers.
- **Code you cannot explain:** learn each phase's concepts first and write its decision record yourself.

## 17. Decision record

**Approved**
1. TDS was excluded from the MVP. Phase 11 added it to the settlement model.
2. Owners can add already-registered users.
3. Voiding invoices and reversing payments are Owner-only, with reasons and audit records.
4. Round-off is an optional business setting, off by default, with the amount stored.
5. Expenses are paid or unpaid, with expense, due and paid dates; no partial payments.
6. Credit notes are the first major financial extension.
7. Server-side sessions replace JWT.
8. Versions were verified in Phase 0 and are locked in [decision record 1](adr/0001-technology-versions.md).
9. Tailwind CSS with shadcn/ui, adding components only when needed.
10. MIT licence.
11. Local Docker demonstration first; public deployment is revisited after the MVP is stable.
12. Only Owners can reopen paid expenses or void expenses, each with a mandatory reason and audit event. Original expense payments are always preserved.
13. Discounts are line-level only in the MVP; invoice-level discounts are deferred.
