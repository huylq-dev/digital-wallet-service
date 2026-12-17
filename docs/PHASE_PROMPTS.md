# Phase prompts

Ready-to-paste prompts for Claude Code. Use one phase per session (start fresh or `/clear`), and start in plan mode (Shift+Tab) so you review the plan before any code is written.

Every phase uses this frame; add the phase-specific line after it.

```
Read CLAUDE.md and docs/PROJECT_BRIEF.md. We are doing phase <N> only (<name>).
Do not write code yet: give me a plan, and flag anything in the brief that is
ambiguous or that you would change, with reasons. After I approve, implement it in
small commits. When done: run ./mvnw verify, check the result against this phase's
"done when" in section 11, list any deviations from the brief, and add or update the
relevant ADR in docs/adr/. If something conflicts with the brief, stop and ask.
```

## Phase 0 - Foundation

```
Phase-specific: project skeleton (Java 21, Spring Boot 3, Maven wrapper), docker-compose
with postgres, redis and rabbitmq (healthchecks), application profiles, Flyway baseline,
ProblemDetail global exception handler with ErrorCode, correlation-id logging (JSON logs),
Actuator health/readiness, Spotless, JaCoCo gate, ArchUnit rules from brief section 8,
.env.example, and a GitHub Actions CI pipeline running ./mvnw verify. Create a short
README.md stub only if none exists. Confirm that .gitignore, .editorconfig, .gitattributes, CONTRIBUTING.md,
.github/pull_request_template.md and .github/dependabot.yml already exist and keep them
(extend, do not overwrite). Add a gitleaks secret-scan step to CI. No feature code yet.
```

## Phase 1 - Schema and auth

```
Phase-specific: Flyway migrations for all tables in brief section 6 (users, wallets,
transactions, outbox_event, audit_log, processed_event, refresh_tokens) with the indexes
and constraints listed, seeded admin migration, register/login/refresh/logout, JWT
filter, ADMIN/USER roles, BCrypt, hashed rotating refresh tokens. Register creates a USER
plus an ACTIVE wallet with the default daily limit. Include tests for auth flows and
role checks. Also: admin_audit_log table, login throttling (5 failed attempts per
username per 15 minutes -> 429), CORS allow-list from configuration, request body size
limit, and log masking so no password or token is ever logged.
```

## Phase 2 - Wallet and top-up

```
Phase-specific: GET /wallets/me with a Redis cache-aside balance summary evicted AFTER
commit, top-up behind the PaymentProvider interface (fake implementation), Idempotency-Key
header accepted but not enforced yet, paginated transaction history. Prove there is no
N+1 (for example with a Hibernate statistics test). Top-up is rejected on a LOCKED wallet.
```

## Phase 3 - Transfer core

```
Phase-specific: TransferService using WalletService to lock both wallets ordered by id
(SELECT ... FOR UPDATE with a lock timeout), small ordered validator steps in
TransferValidator, daily-limit SUM evaluated under the sender lock using the injected
Clock and the configured timezone, FAILED-vs-rollback semantics from brief section 4
item 8, and an outbox row written in the same transaction. Write the concurrency tests
from brief section 10 together with the code: conservation of money, A<->B deadlock,
daily-limit race. No idempotency or rate limit yet.
```

## Phase 4 - Idempotency and rate limit

```
Phase-specific: IdempotencyService wrapper called explicitly from the two POST
controllers, IdempotencyStore interface with a Redis implementation (IN_PROGRESS then
result, TTL 24h), payload hash, DB unique constraint (initiated_by, idempotency_key) as
the real guard with replay from the stored row, 409 for in-flight, 422 for key reuse.
RateLimiter as a filter with an atomic Lua sliding window (5 per 10 s per user, fail
open). Tests: 20 parallel identical requests give one debit; 6th request gets 429;
behavior with Redis down.
```

## Phase 5 - Admin

```
Phase-specific: admin endpoints to list wallets, lock/unlock a wallet, set the daily
limit, and view all transactions with filters and pagination. Evict the balance cache on
admin changes. Tests: non-admin gets 403; a locked wallet blocks transfers and top-ups. Every admin change writes exactly one
admin_audit_log row (admin, action, target, old and new value) in the same transaction;
add GET /admin/audit-logs (paged) and test it.
```

## Phase 6 - Messaging

```
Phase-specific: OutboxRelay (scheduled, FOR UPDATE SKIP LOCKED batches, publisher
confirms), fan-out exchange transaction.events with notification.queue and audit.queue,
dead-letter exchange and DLQs, manual ack, Spring Retry 3 attempts then reject without
requeue, idempotent consumers (processed_event, unique event_id in audit_log). Tests with
Testcontainers and Awaitility: a poison message ends in the DLQ; a duplicate event creates
no duplicate audit row.
```

## Phase 7 - Hardening

```
Phase-specific: no new features. Review the whole codebase against brief sections 8
and 9 and CLAUDE.md, list violations, fix them. Fill test gaps, raise coverage on the
service layer, add timeouts on DB/Redis/RabbitMQ calls, add Micrometer metrics (transfers
by status, idempotency replays, DLQ depth). Add the reconciliation test (sum of balances equals sum of SUCCESS top-ups), a k6 load
test against the targets in brief section 13 (record the results in docs/), and retention
jobs (purge PUBLISHED outbox rows after 7 days, expired refresh tokens daily). Report what
you changed and why.
```

## Phase 8 - Delivery

```
Phase-specific: multi-stage non-root Dockerfile, app added to docker-compose, graceful
shutdown, finalize README.md (replace every placeholder, run and verify every command,
remove TODO markers, link docs/architecture.md), complete the ADRs for brief section 9,
Swagger annotations, Postman collection in docs/postman/. Verify that a fresh clone runs
end to end with one command. Add a Trivy image scan to CI and finalize docs/runbook.md
(replace guesses with the real metric names, endpoints and commands you verified).
```

## When Claude Code drifts

- Stop it, point to the exact rule in CLAUDE.md or the brief section, and ask it to redo the step.
- If the new direction is actually better, update the brief and the ADR first, then the code.
- Review the diff of every commit before moving to the next phase.
