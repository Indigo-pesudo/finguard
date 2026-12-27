# 11. Docker demo and browser tests

- **Status:** accepted when the Phase 7 pull request is merged
- **Date:** 2026-12-27

## Context

A stranger should be able to run FinGuard without installing Java or Node, and the main journeys should be checked in a
real browser. Behind a proxy, every visitor seems to have the proxy's address, so they would share one login limit.

## Decision

**The demo**
- `compose.demo.yaml` runs Nginx, the backend and PostgreSQL. It is a separate Compose project with its own database, so
  it never touches development data.
- Only Nginx has a port, and only on `127.0.0.1`. The backend and database can be reached only inside Docker.
- There is no ready-made account. A known password in a public repository is a bad habit.

**The visitor's address**
- Nginx replaces `X-Forwarded-For` with the address it sees, so a value invented by the browser is lost.
- The backend believes that header only in the demo (`SERVER_FORWARD_HEADERS_STRATEGY=native`), where Nginx is the only
  way in. Everywhere else it ignores the header.
- So publishing a port of the backend container would let anyone avoid the login limit.

**Browser tests**
- Playwright runs a few journeys in Chromium against the demo, so the tests also cover Nginx and the images.
- Each test creates its own accounts and expects amounts worked out by hand.
- A failed test is never repeated automatically, because that hides real timing problems.
- Tests also fail on script errors and on anything that the Content Security Policy blocks.

## Alternatives

- **Trusting only one fixed address for Nginx:** stricter, but a fixed Docker network can clash with networks that
  already exist on someone's computer.
- **Browser tests against the development servers:** faster to start, but they would not test what people run.

## Limits

- With Docker Desktop, all visitors on the same computer have the address of Docker's gateway.
- The demo has no HTTPS and no backups, so it must not be put on the internet as it is.
- Firefox and Safari are not tested.
