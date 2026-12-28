# 3. Login and session settings

- **Status:** accepted when the Phase 1 pull request is merged
- **Date:** 2026-12-27

## Context

The architecture chose server-side sessions, CSRF tokens, strong password hashing and login rate
limiting. This record fixes the details.

## Decision

**Passwords**
- 12 to 72 characters, with no rules about symbols or capitals. Length matters more.
- bcrypt with cost 12. It reads only 72 bytes, so longer passwords are rejected, never cut short.
- Stored hashes name their method, so a stronger one can be introduced later.

**Sessions**
- Stored in PostgreSQL and ended after 30 minutes without a request.
- Logging in always creates a new session and CSRF token. Logging out deletes the session.
- A session holds only the user's ID. Other details are read from the database each time.

**Access**
- Every URL needs a login except register, login, the health check and logout.

**Rate limits**, each per 15 minutes
- 5 failed logins for one email from one network address
- 50 failed logins from one network address
- 20 registrations from one network address
- Attempts are counted in PostgreSQL before the password is checked, so restarts and parallel
  guesses cannot get around the limit. Emails and addresses are stored only as hashes.

**Users**
- IDs are UUIDs (version 7), so they cannot be guessed from one another.
- Emails are stored in lower case. Only ASCII addresses are accepted.

## Alternatives

- **Argon2** resists specialised hardware better than bcrypt, but needs another library.
- **Locking the account** after failures, whatever the address, would stop attacks from many
  addresses, but would let anyone lock a user out.
- **Limits in memory** are simpler, but reset on restart and are not shared between servers.

## Consequences

- Registration says when an email is already registered. Hiding that needs email verification,
  which is not in the MVP. For the same reason, there is no password reset yet, and nothing
  proves that a user owns their address.
- An attacker with many network addresses gets five guesses from each one.
- Behind a proxy, every request seems to come from the proxy's address, so users would share one
  limit. This already happens in development through Vite. In the Docker demo, Nginx passes on
  the real address: see [decision record 11](0011-demo-and-browser-tests.md).
- Logging in and out is not in the audit log, which arrives in Phase 2.
