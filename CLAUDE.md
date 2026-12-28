# FinGuard: working rules

Guidance for Claude Code, the primary development agent. The project owner controls product
direction, financial and security decisions, phase approvals and merging.

## Read first

- `docs/architecture.md`: the approved design. Treat it as authoritative.
- `docs/adr/`: decision records.
- `README.md`: setup, checks, and the date and time zone rules.

Check the code, Git status and CI before assuming a feature is missing or done.
Do not rebuild what already exists.

## Phases

Phases are defined in section 15 of `docs/architecture.md`.

1. Before each phase, present its objectives, features, dependencies, technical risks,
   measurable completion criteria and implementation plan.
2. Wait for explicit approval. Approving one phase never authorises the next.
3. Within an approved phase, handle routine engineering without asking: branches, code,
   migrations, APIs, tests, debugging, refactoring, documentation, commits and pull requests.

## Ask before changing

- Approved architecture, database architecture, project scope or phase objectives
- Technology or framework versions
- Financial calculations, GST or tax behaviour, payment allocation or outstanding balances
- Invoice immutability
- Authentication, authorization or multi-tenant isolation
- Existing functionality, if it would be removed

Also ask before adding a paid service, an external API, or a major dependency with security
or licensing implications.

## Git and pull requests

1. Branch from the latest `main`, with a descriptive name.
2. Implement, test locally, and check the diff for unintended changes.
3. Commit with a message such as `feat: issue invoice with tax snapshot`.
4. Push the branch and open a pull request with a short summary.
5. Wait for GitHub Actions, then fix any failures.

- Never push to `main`, merge a pull request, or bypass branch protection.
- Never force-push or rewrite published history.
- Do not add Claude co-author lines to commits.

## Checks

Docker must be running for backend tests. On macOS or Linux, use `./mvnw`.

- **In `backend/`:** `.\mvnw.cmd verify`
- **In `frontend/`:** `npm run lint`, `npm run typecheck`, `npm test`, `npm run build`

Run the relevant checks for every feature, including security and dependency checks. The
Playwright end-to-end tests run against the Docker demo. See "Browser tests" in `README.md`.

- If a test fails, find the cause. Never disable a test or weaken an assertion to make it pass.
- Only report a test as passed if it was actually run.

## Financial correctness and security

- Use `BigDecimal` and `NUMERIC` for money, never floating point. Follow the approved rounding rules.
- Never silently change historical financial records.
- Preserve invoice snapshots, payment allocation limits, audit history, idempotency,
  transactional consistency and secure sessions.
- Every business-owned query must be limited to its organization, and roles are enforced
  in the backend.
- Test financial edge cases and authorization boundaries.
- Never commit secrets, personal details or real financial data. This repository is public.

## Documentation

Update documentation in the same pull request when APIs, tables, security behaviour, testing
steps or decisions change. Never describe a feature as existing until it is built and tested.

## Reporting

- **After each milestone:** features completed, files changed, tests run and results, known
  issues, remaining work, and decisions needed.
- **At the end of a phase:** also cover backend, frontend and database changes, security
  checks, pull request links, limitations and whether the completion criteria are met.
- Clearly separate completed, partial and unimplemented work.

## When something goes wrong

Stop, keep the user's uncommitted work, report honestly and propose a safe recovery. Never
delete a database or important data, deploy, or do anything irreversible without approval.
