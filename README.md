# FinGuard

Invoicing-led finance management for small businesses in India: invoices, payments,
expenses, explainable alerts and a cash forecast.

> **Status: MVP complete.** Alerts, a cash forecast, credit notes, TDS, budgets and CSV import were added after it. FinGuard is not hosted anywhere: you run it on
> your own computer.

FinGuard is a learning project. It is not GST-compliant accounting software and must not
be used with real financial data.

![The dashboard: money in and out, what customers owe, and who is late](docs/images/dashboard.png)

- **Invoices** with GST, that never change once issued, and that you can print or save as a PDF
- **Credit notes** for returned goods or a wrong price, which lower what is owed without changing the invoice
- **Payments** that can cover several invoices, and are reversed instead of deleted
- **TDS** that a customer deducted before paying, kept apart from the money received
- **Expenses** by category, with their due dates, and a list of those that come back, such as rent
- **Budgets:** a monthly limit for each expense category, compared with what was spent
- **Import** of contacts and expenses from a spreadsheet (CSV), checked row by row before anything is saved
- **A dashboard** of what came in, what went out and what is still owed
- **Alerts** about unusual expenses, budgets, late customers and possible duplicates, each with its reason
- **A 13-week cash forecast** from your invoices, bills, recurring expenses and usual spending
- **Several businesses**, with Owner, Accountant and Viewer roles, and a log of who changed what

## Try it

You only need [Docker Desktop](https://www.docker.com/products/docker-desktop/), running, and Git. The commands are for
PowerShell. On macOS or Linux, use `cp` instead of `Copy-Item`.

```powershell
git clone https://github.com/Indigo-pesudo/finguard.git
cd finguard
Copy-Item .env.example .env
docker compose -f compose.demo.yaml up -d --build --wait
```

The first start takes several minutes, because it downloads and builds everything. Then open <http://127.0.0.1:8088>.
Only your own computer can reach it.

**A tour of about five minutes.** Use invented details only.

1. **Create an account**, then choose **Add a business**. Pick the GST status "Regular" and use the GSTIN
   `27AAPFU0939F1ZV` with the state Maharashtra to see GST on invoices.
2. **Tax rates:** add "GST 18%" with 18 percent, valid from 1 April 2026.
3. **Contacts:** add a customer in Maharashtra.
4. **Invoices:** create one for that customer, save the draft, then issue it. It now has a number and is locked.
5. On the invoice, choose **Record a payment** and enter less than the total. The rest is still owed.
6. **Expenses:** record one, then mark it as paid.
7. **Dashboard:** compare the figures with what you entered.
8. **Payments:** open the payment and reverse it. The dashboard now lists it under Corrections.
9. **Alerts:** record the same expense twice for one vendor, then choose **Check now**.
10. **Forecast:** enter a **Cash balance**, then add a recurring expense under **Expenses** and see it in the weeks.
11. **Credit note:** on an invoice that is still owed, choose **Issue a credit note**, check the amounts and issue it.
12. **TDS:** record a payment and enter what the customer deducted. **Payments** > **TDS by year** has the totals.
13. **Budget:** under **Expenses** > **Budgets**, set a limit for a category you have spent on.
14. **Import:** under **Contacts** > **Import contacts**, download the template, fill in a few rows and choose the file.

To see the roles, create a second account in a private window and add its email under **Members**.

- **Stop and keep your data:** `docker compose -f compose.demo.yaml down`
- **Stop and permanently delete the demo's data:** `docker compose -f compose.demo.yaml down -v`

The demo has its own database, separate from the one for development.

![An issued tax invoice with CGST and SGST](docs/images/invoice.png)

## Known limits

- **Not for real financial data.** FinGuard is not GST-compliant accounting software, and there are no backups.
- **No password reset or email verification.** Someone who forgets their password cannot get back in.
- **TDS is recorded, not calculated.** FinGuard does not check rates or certificates, and TDS you deduct from vendors is not supported.
- **No refunds.** A fully paid invoice cannot be credited, because FinGuard cannot record money you owe a customer.
- **No debit notes, input tax credit, vendor refunds, part payments of expenses or bill uploads.**
- **The cash forecast is a planning aid, not financial advice.** It misses new sales, seasons, loans and tax payments.
- **Import only reads CSV files** with contacts or expenses, up to 1,000 rows and 1 MB, and an import cannot be undone in one step.
- **No profit figure, charts or exports.** The dashboard shows cash movement, not profit.
- **Not ready for the internet.** The demo has no HTTPS. Hosting it needs its own review.

The [decision records](docs/adr) explain the limits of each part.

## Technology

- **Backend:** Java 25, Spring Boot 4.2, Spring Security, Spring Session, Flyway, Spring Data JPA
- **Frontend:** React 19, TypeScript, Vite, Tailwind CSS, shadcn/ui
- **Database:** PostgreSQL 18

## Develop: what you need

- JDK 25, with `JAVA_HOME` set
- Node.js 26
- Docker Desktop, running

Maven is not needed: the Maven Wrapper downloads the right version.

## Setup

The commands below are for PowerShell. On macOS or Linux, use `./mvnw` instead of
`.\mvnw.cmd`.

**1. Create your local settings**, then open `.env` and change all three passwords. Git ignores this file.

```powershell
Copy-Item .env.example .env
```

**2. Start PostgreSQL**

```powershell
docker compose up -d --wait
```

**3. Start the backend** in a new terminal

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Check <http://127.0.0.1:8080/actuator/health>. It should show `"status":"UP"`. The backend only
accepts connections from your own computer; the `SERVER_ADDRESS` variable can change that.

**4. Start the frontend** in another terminal

```powershell
cd frontend
npm ci
npm run dev
```

Open <http://localhost:5173> and create an account. Use invented details only.

## Checks

These are the same checks that run in GitHub Actions. Backend tests need Docker, but not
the development database.

```powershell
cd backend
.\mvnw.cmd verify
```

```powershell
cd frontend
npm run lint
npm run api:check
npm run typecheck
npm test
npm run build
```

**Browser tests** run the main journeys against the demo, which must be running. If you changed the code, start the
demo again with `--build` first.

```powershell
cd frontend
npx playwright install chromium
npm run test:e2e
```

Each run creates seven accounts, and one address can create 20 in 15 minutes. After more than that, delete the demo's data.

## Database changes

Flyway runs the SQL files in `backend/src/main/resources/db/migration` when the backend
starts. Hibernate then checks that the code matches the tables, and never changes them.
Do not edit a migration after sharing it; add the next numbered file.

Flyway and the application use different database roles. The application cannot change tables,
so every table change must be a migration. See [the decision record](docs/adr/0002-database-roles.md).

- **Stop PostgreSQL and keep data:** `docker compose down`
- **Stop and permanently delete local data:** `docker compose down -v`

## Login and sessions

Endpoints are under `/api/v1/auth`: `POST /register`, `POST /login`, `POST /logout` and `GET /me`.

- **Sessions** are stored in PostgreSQL and end after 30 minutes without a request.
- **Changing data needs a CSRF token.** Any `GET` request sets an `XSRF-TOKEN` cookie; send its value
  back in an `X-XSRF-TOKEN` header. `frontend/src/lib/api.ts` does this for you.
- **Five wrong passwords** block that email from your network address for up to 15 minutes. To clear
  this during development, delete the rows in the `rate_limits` table.
- **There is no password reset or email verification yet.**

See [the decision record](docs/adr/0003-login-and-sessions.md) for the reasons.

## Businesses and roles

A user can belong to several businesses, with a different role in each.

- **Owner:** can do everything, including voiding invoices, reversing payments, reopening and voiding expenses, business details, tax rates, members and the activity log
- **Accountant:** manages contacts, expense categories and recurring expenses, drafts and issues invoices, and records payments, expenses and cash balances
- **Viewer:** can only look

See [the decision record](docs/adr/0004-business-access-and-audit.md) for the reasons.

## Money and tax

- **Never use `double` or `float`.** Use `BigDecimal` in Java, `NUMERIC` in SQL and text in the API.
- **Round only with `Money`.** It rounds half up.
- **The frontend shows amounts with `formatMoney` and never calculates them.**
- **Work out expected test values by hand**, not from the program's output.

Tax rates are data that each business enters. See
[the decision record](docs/adr/0006-tax-rates-and-draft-invoices.md) for the rules.

**Issued invoices never change.** The database refuses it too. They get their number, title and own copy of the
seller and customer when issued. See [the decision record](docs/adr/0007-issuing-invoices.md) for the GST rules used
and what an accountant should check.

**Payments never change either.** A wrong one is reversed with a reason. The database view `invoice_balances` is the
only definition of what is still owed. See [the decision record](docs/adr/0008-payments.md).

**Credit notes never change either.** They use the taxes saved on the invoice, and several of them add up to it exactly.
FinGuard does not check the deadlines and conditions of GST law. See
[the decision record](docs/adr/0015-credit-notes.md).

**TDS** that a customer deducted is recorded beside the payment, or alone for an earlier payment. It settles the invoice
but is never money received. TDS entered with a payment is reversed with it. See
[the decision record](docs/adr/0016-tds.md).

**Expenses** can be edited only while unpaid. To correct a paid one, an Owner reopens it; the old payment stays in its
history. Amounts include GST, and FinGuard does not calculate input tax credit. See
[the decision record](docs/adr/0009-expenses.md).

**Recurring expenses are only a plan.** An expense can be the bill for one month, and a month has one bill. This link is
the only thing that can change on a paid expense. See
[the decision record](docs/adr/0013-recurring-expenses-and-cash-balances.md).

**The forecast is calculated in `CashForecast`**, without a database or a clock, and never stored. See
[the decision record](docs/adr/0014-cash-forecast.md) for its rules and how it was tested.

**Reports only read.** Money in and out uses the payment date, and spending uses the expense date. Reversed payments and
void records do not count. See [the decision record](docs/adr/0010-dashboard-and-reports.md).

## Adding a feature

Copy the pattern of contacts: `backend/.../contacts` and `frontend/src/features/contacts`.

1. **Table:** add a migration. Include `organization_id` and `UNIQUE (organization_id, id)`.
2. **Repository:** extend `Repository`, not `JpaRepository`, and pass the business ID to every method.
3. **Service:** lock the record, compare its version, then call `AuditLog.record` in the same transaction.
4. **Endpoint:** put it under `/api/v1/organizations/{organizationId}` with `@RequiresPermission`.
   Without that, it refuses every request.
5. **Access test:** add it to `TenantAccessTest`. Without that, the build fails.
6. **Types:** mark fields that can be null with `@Nullable`, then update the generated files:

   ```powershell
   cd backend
   .\mvnw.cmd test "-Dtest=ApiDescriptionTest" "-Dopenapi.update=true"
   cd ../frontend
   npm run api:types
   ```

7. **Screens:** start every query key with `businessKey(id)`, so businesses never share cached data.
8. **Activity log:** add labels for new actions and fields in `features/organizations/labels.ts`.

See [the decision record](docs/adr/0005-contacts-and-generated-types.md) for the reasons.

## Dates and time zones

The backend runs in UTC, but business dates follow India (`Asia/Kolkata`).

- **Exact moments**, such as "issued at": use `Instant` in Java and `TIMESTAMPTZ` in SQL.
- **Business dates**, such as a due date: use `LocalDate` and `DATE`.
- **Never use `LocalDate.now()` alone.** From midnight to 5:30 am in India it returns yesterday.
  Pass in a `Clock` and convert it to `Asia/Kolkata`.
- **Test date rules with a fixed clock** on both sides of midnight in India, for example
  `2026-12-26T18:29:59Z` (26 December) and `2026-12-26T18:30:00Z` (27 December).

**Running tests from an IDE:** Maven sets the UTC time zone, but some IDEs ignore that setting. If
tests fail with `invalid value for parameter "TimeZone": "Asia/Calcutta"`, add
`-Duser.timezone=UTC` to the VM options of the test run configuration.

## Problems?

- **Password authentication failed, or a role does not exist:** passwords and roles are only set
  when the database volume is first created. After changing `.env`, delete the local data with
  the command above and start again.
- **Port 5432 is in use:** change `POSTGRES_PORT` in `.env`.
- **Port 8088 is in use:** add `DEMO_PORT=8090` to `.env`, or another free port.
- **Tests cannot find Docker:** start Docker Desktop and wait until it is ready.

## Project layout

- `backend/`: Spring Boot application, with one package per business module
- `frontend/`: React application
- `docs/architecture.md`: the approved design
- `docs/adr/`: decision records
- `.github/`: CI and dependency updates
- `compose.yaml`, `docker/`: local PostgreSQL and its roles
- `compose.demo.yaml`, `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`: the demo
- `frontend/e2e/`: browser tests

## Licence

[MIT](LICENSE)
