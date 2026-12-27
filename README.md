# FinGuard

Invoicing-led finance management for small businesses in India: invoices, payments,
expenses and, later, explainable alerts and cash-flow forecasts.

> **Status: Phase 6, expenses and reports.** You can register, run several businesses, give members roles, see
> who changed what, keep customers and vendors, set up tax rates, and draft, issue, print and
> void invoices, record payments and expenses, and see on a dashboard
> what came in, what went out and what is still owed.

FinGuard is a learning project. It is not GST-compliant accounting software and must not
be used with real financial data.

## Technology

- **Backend:** Java 25, Spring Boot 4.2, Spring Security, Spring Session, Flyway, Spring Data JPA
- **Frontend:** React 19, TypeScript, Vite, Tailwind CSS, shadcn/ui
- **Database:** PostgreSQL 18

## What you need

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
- **Accountant:** manages contacts and expense categories, drafts and issues invoices, and records payments and expenses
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

**Known limit: TDS.** If a customer deducts tax before paying, FinGuard cannot record that part. The invoice stays
partly paid. Never enter TDS as money received.

**Expenses** can be edited only while unpaid. To correct a paid one, an Owner reopens it; the old payment stays in its
history. Amounts include GST, and FinGuard does not calculate input tax credit. See
[the decision record](docs/adr/0009-expenses.md).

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
- **Tests cannot find Docker:** start Docker Desktop and wait until it is ready.

## Project layout

- `backend/`: Spring Boot application, with one package per business module
- `frontend/`: React application
- `docs/architecture.md`: the approved design
- `docs/adr/`: decision records
- `.github/`: CI and dependency updates
- `compose.yaml`, `docker/`: local PostgreSQL and its roles

## Licence

[MIT](LICENSE)
