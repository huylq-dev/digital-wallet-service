# Wallet Service - Project Brief

Single source of truth for the goal, design and build plan. Claude Code: read this before writing code, build phase by phase (section 11), and update the ADRs in `docs/adr/` as each decision is implemented.

## 1. Goal

A backend service where users hold a wallet, top up money and transfer money to other users. Admins manage wallet status and daily transfer limits and can view all transactions.

The one requirement that outranks everything else: **balances must always be correct, even under concurrent requests.**

This is a learning/demo project (no real money) but is built to enterprise standards: correctness under concurrency, idempotency, observability, automated tests, CI, documentation.

Out of scope: a real payment gateway (top-up is simulated behind a `PaymentProvider` interface), KYC/AML, PCI compliance, multi-currency, high availability / Kubernetes.

## 2. Stack

- Java 21, Spring Boot 3.x, Maven (single module)
- Spring Data JPA, PostgreSQL, Flyway (never `ddl-auto`)
- Spring Security + JWT (access + refresh tokens), roles `ADMIN` / `USER`
- Redis (idempotency keys, wallet balance cache, rate limit)
- RabbitMQ via Spring AMQP (fan-out exchange, outbox pattern)
- springdoc-openapi (Swagger), Actuator, Micrometer
- Tests: JUnit 5, Mockito, Testcontainers (Postgres, Redis, RabbitMQ), Awaitility, ArchUnit
- Quality: Spotless, JaCoCo coverage gate, GitHub Actions CI
- Docker multi-stage image, docker-compose (app + postgres + redis + rabbitmq)

## 3. Business rules (from the ITPM spec)

- ADMIN: sets wallet status (ACTIVE / LOCKED), sets the daily transfer limit, views all transactions.
- USER: tops up their wallet, transfers money to another wallet, views their own balance and transaction history.
- Top-up and transfer are auto-approved (synchronous, no approval workflow).
- Transfer checks, all of which must pass: both wallets ACTIVE, amount > 0, sender has enough balance, (total transferred today + amount) <= sender's daily limit.
  - Pass: debit sender, credit receiver, save transaction SUCCESS.
  - Fail: save transaction FAILED with a reason; no balance changes.
- Every money request carries an `Idempotency-Key`. Sending the same request twice must not move money twice.

## 4. Decisions and assumptions (confirmed unless marked)

1. One wallet per user. One currency (VND), stored as `NUMERIC(19,2)`, `BigDecimal` in code.
2. "Today" = calendar day in `Asia/Ho_Chi_Minh` (configurable). Window is `[start of day, now]`.
3. Top-ups are simulated, do NOT count toward the daily limit, and are rejected on a LOCKED wallet.
4. A LOCKED wallet can neither send nor receive transfers.
5. Sender is taken from the JWT, never from the request body. The client sends only receiver account + amount.
6. Extra validation rules: sender != receiver, amount scale <= 2 and >= 0.01, configurable max amount.
7. Admins have no wallet. `POST /auth/register` creates a USER and publishes an in-process `UserRegistered` event; a listener in `wallet` creates the ACTIVE wallet (default daily limit 50,000,000, account number = 10 random digits) synchronously in the same DB transaction, so registration is all or nothing and `auth` never depends on `wallet`. The first ADMIN (`admin`) is inserted by a Flyway migration with an unusable password hash; at startup the application sets the BCrypt hash from the `ADMIN_INITIAL_PASSWORD` environment variable if the hash is still the placeholder. No password is stored in git.
8. Failure semantics (important):
   - **Business failure** (locked wallet, insufficient balance, daily limit exceeded): commit a FAILED transaction row with a reason code. No balances change. The result is replayed for the same idempotency key. HTTP 422.
   - **Bad input** (malformed body, amount <= 0, sender == receiver): HTTP 400, nothing recorded.
   - **Receiver not found**: HTTP 404, nothing recorded.
   - **Technical failure** (DB/lock timeout, crash): roll everything back, record nothing, release the idempotency key, return 503/504. The client retries with the same key. The spec's "latency" reason is this case; it is an API error, not a stored business outcome.
9. Admin actions that change state (lock, unlock, daily-limit change) are audited in `admin_audit_log` (who, what, old value, new value, when), written in the same DB transaction as the change. The table is append-only for the application.
10. Login is throttled: at most 5 attempts per username per 15 minutes; the 6th gets 429 with `Retry-After`, even with the right password. The attempt is counted before the password is checked (atomic Redis Lua counter), and a successful login clears the counter. Fails open if Redis is down. Known trade-off: anyone can lock a known username out for 15 minutes.

## 5. Architecture

Diagrams (system overview, transfer workflow, messaging, data model, package dependencies) are in `docs/architecture.md`.

One Spring Boot application with three backing services.

- PostgreSQL: source of truth for all money. If Redis or RabbitMQ lose data, nothing is lost or double-spent.
- Redis: idempotency fast path (TTL 24h), wallet balance summary cache (evict after commit), rate limit (5 requests per 10 s per user).
- RabbitMQ: `TransactionEvent` published after each completed or failed transaction to a fan-out exchange, consumed by a notification queue and an audit queue.

### Transfer request flow

1. `POST /api/v1/transfers` with `Authorization` and `Idempotency-Key`.
2. JWT validated; rate limiter checked (over limit -> 429 with `Retry-After`).
3. Idempotency check: key already completed -> replay stored result; key in flight -> 409; new key -> continue.
4. Begin DB transaction. Lock both wallets with `SELECT ... FOR UPDATE`, ordered by id ascending (prevents A->B / B->A deadlock). Lock timeout configured.
5. Validate rules (section 3). Daily total = `SUM` of the sender's SUCCESS transfers today, evaluated under the sender lock so parallel transfers cannot both pass.
6. Pass: debit, credit, insert transaction SUCCESS. Fail: insert transaction FAILED + reason. In both cases insert an `outbox_event` row in the same transaction.
7. Commit.
8. After commit: evict balance cache for both wallets; store the idempotency result in Redis (TTL 24h).
9. Respond. The outbox relay publishes the event to RabbitMQ asynchronously.

### Idempotency (two layers)

- Redis: fast replay, `IN_PROGRESS` marker then final response, TTL 24h.
- PostgreSQL: unique constraint `(initiated_by, idempotency_key)` on `transactions` is the real guard. A concurrent duplicate blocks on the unique index until the first commits, then fails; catch it and replay from the stored row. If Redis is empty, rebuild the replay from the row.
- Store a hash of the payload with the key. Same key + different payload -> 422 `IDEMPOTENCY_KEY_REUSED`.

### Messaging (transactional outbox)

- Write `outbox_event` in the same DB transaction as the money movement. A scheduled relay reads NEW rows in batches (`FOR UPDATE SKIP LOCKED`), publishes with publisher confirms, marks them PUBLISHED.
- Exchange `transaction.events` (fan-out) -> queues `notification.queue` and `audit.queue`. Each queue has a dead-letter exchange and DLQ.
- Consumers: manual ack, Spring Retry 3 attempts with backoff, then reject with requeue=false -> DLQ.
- Idempotent consumers: audit consumer relies on unique `event_id` in `audit_log`; notification consumer records `(event_id, consumer)` in `processed_event`. Duplicates are ignored.
- Event payload: `eventId`, `transactionNo`, `type`, `status`, `senderAccNo`, `receiverAccNo`, `amount`, `failureReason`, `occurredAt`.

### Cache and rate limit

- Balance summary: cache-aside `wallet:summary:{accountNo}`, evicted after commit (never before), short safety TTL. Validation during a transfer always reads the DB under lock, never the cache.
- Rate limit: atomic Lua sliding window, key per user, 5 per 10 s. If Redis is down, fail open (and idempotency falls back to the DB).

### Security

- Access token ~15 min, refresh token ~7 days stored hashed in a `refresh_tokens` table and rotated on use; logout revokes. BCrypt for passwords.
- Users can only act on their own wallet and read their own transactions. Admin endpoints require `ROLE_ADMIN`.
- Secrets only from environment variables. The JWT secret is at least 256 bits.
- Hardening: CORS allow-list from configuration (no wildcard), Spring Security default headers, request body size limit, password minimum length 8.
- Logs never contain passwords, tokens or full request bodies; account numbers are masked except the last 4 digits.

## 6. Data model

- `users`: id PK, username UK, password_hash, role (ADMIN|USER), created_at
- `wallets`: id PK, account_no UK, user_id FK UK, balance (CHECK >= 0), daily_limit, status (ACTIVE|LOCKED), version, created_at, updated_at
- `transactions`: id PK, transaction_no UK, initiated_by (user id), idempotency_key, payload_hash, type (TOPUP|TRANSFER), sender_acc_no (null for top-up), receiver_acc_no, amount, status (SUCCESS|FAILED), failure_reason, remarks, submitted_at, executed_at. UK `(initiated_by, idempotency_key)`. Indexes: `(sender_acc_no, status, executed_at)`, `(receiver_acc_no, executed_at)`. Account numbers are plain columns (no `@ManyToOne`) to avoid N+1.
- `outbox_event`: event_id UUID PK, transaction_id, payload, status (NEW|PUBLISHED), created_at, published_at
- `audit_log`: event_id UUID PK, transaction_no, payload, created_at
- `processed_event`: (event_id, consumer) composite PK, processed_at
- `refresh_tokens`: id PK, user_id, token_hash, expires_at, revoked
- `admin_audit_log`: id PK, admin_user_id FK, action (WALLET_LOCKED|WALLET_UNLOCKED|DAILY_LIMIT_CHANGED), target_account_no, old_value, new_value, created_at

Failure reason codes: `WALLET_LOCKED`, `INSUFFICIENT_BALANCE`, `DAILY_LIMIT_EXCEEDED`.

## 7. API (base path `/api/v1`)

| Area | Endpoint |
|---|---|
| Auth | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| User | `GET /wallets/me`, `POST /wallets/me/top-ups`, `POST /transfers`, `GET /transactions` (paged, filterable), `GET /transactions/{no}` |
| Admin | `GET /admin/wallets`, `PATCH /admin/wallets/{acc}/status`, `PATCH /admin/wallets/{acc}/daily-limit`, `GET /admin/transactions`, `GET /admin/audit-logs` (paged) |

`Idempotency-Key` header (UUID) is required on both POST money endpoints.

Error contract: RFC 7807 `ProblemDetail` with a stable `code`. Mapping: 400 validation, 401/403 auth, 404 not found, 409 request in flight, 422 business failure or key reuse, 429 rate limit, 503/504 technical timeout.

## 8. Package structure

```
com.example.wallet
  config/        SecurityConfig, RedisConfig, RabbitConfig, OpenApiConfig, ClockConfig, AppProperties
  common/        exception (ErrorCode, BusinessException, GlobalExceptionHandler), web (CorrelationIdFilter, PageResponse)
  auth/          controller, service, security, domain, repository, dto
  wallet/        controller, service, domain, repository, dto
  transaction/   controller, service, domain, repository, payment (PaymentProvider + fake), dto
  admin/         controller, service, domain (AdminAuditLog), repository, dto
  idempotency/   IdempotencyService, IdempotencyStore (interface), RedisIdempotencyStore, PayloadHasher
  ratelimit/     RateLimitFilter, RateLimiter (interface), RedisRateLimiter
  messaging/     event, outbox (OutboxRelay), consumer (notification, audit, processed_event)
resources: application*.yml, logback-spring.xml, scripts/rate_limit.lua, db/migration/V1..Vn
tests: per-feature unit tests, integration/ (Testcontainers), concurrency/, architecture/ (ArchUnit)
repo root: pom.xml, Dockerfile, docker-compose.yml, .env.example, .gitignore, .editorconfig, .gitattributes, README.md, CLAUDE.md, CONTRIBUTING.md
           .github/ (workflows/ci.yml, dependabot.yml, pull_request_template.md)
           docs/ (PROJECT_BRIEF.md, architecture.md, runbook.md, PHASE_PROMPTS.md, adr/, images/, postman/)
```

Dependency rules (enforce with ArchUnit):
- Within a feature: controller -> service -> repository; never skip a layer.
- Across features: `transaction` -> `wallet` -> `auth`; `admin` -> `wallet` + `transaction`. `wallet` must not depend on `transaction`.
- `transaction` calls `WalletService` (e.g. "lock and load these two wallets in order"), never `WalletRepository` directly.
- Only `messaging` talks to RabbitMQ. Only `idempotency` and `ratelimit` talk to Redis, plus the balance cache in `wallet`.
- Entities never leave the service layer; controllers use record DTOs.

Interfaces only where there is a real seam: `PaymentProvider`, `IdempotencyStore`, `RateLimiter`, `TransactionEventPublisher`, and inject `java.time.Clock`. Services and Spring Data repositories otherwise stay as plain classes / the interfaces Spring Data already gives.

Idempotency is called explicitly from the two POST controllers as a wrapper (`execute(userId, key, payloadHash, () -> service call)`), not hidden in a filter, because the response must be stored and replayed. The rate limiter is a filter.

## 9. Concurrency design decisions (write each as an ADR)

1. Pessimistic row locks, ordered by id. Optimistic locking would cause retry storms on hot wallets. `@Version` stays as a safety net; Read Committed is enough once rows are locked.
2. Business vs technical failure semantics (section 4, item 8).
3. Idempotency in two layers (Redis + DB unique constraint).
4. Transactional outbox instead of publishing after commit (avoids the dual-write problem).
5. Cache evicted after commit; validation never reads the cache.
6. Daily-limit check inside the sender lock.

## 10. Testing strategy

- Unit (JUnit + Mockito): `TransferValidator` / `TransferService`, one test per failure reason; clock-controlled daily-limit tests.
- Integration (Testcontainers Postgres + Redis + RabbitMQ): full register -> login -> top-up -> transfer -> history flow; admin lock/limit; auth and role checks.
- Concurrency (must exist, the headline requirement):
  - 100 concurrent random transfers between a few wallets: total money unchanged, no negative balance.
  - Opposite-direction transfers A<->B in parallel: no deadlock.
  - Same idempotency key sent 20 times in parallel: exactly one debit.
  - Daily limit: parallel transfers that would together exceed the limit; only the allowed ones succeed.
- Messaging: poison message ends in the DLQ after 3 tries; duplicate event creates no duplicate audit row (use Awaitility).
- Rate limit: 6th request within 10 s gets 429. Login throttling: 6th failed login within 15 minutes gets 429.
- Admin audit: every lock, unlock and limit change writes exactly one `admin_audit_log` row with the old and new value.
- Reconciliation invariant: after the concurrency tests, `SUM(wallets.balance)` equals `SUM(amount)` of SUCCESS top-ups and no balance is negative.
- Resilience: behavior with Redis unavailable.
- Architecture: ArchUnit rules from section 8.

## 11. Implementation plan

| Phase | Build | Done when |
|---|---|---|
| 0 Foundation | Project skeleton, compose with 3 services, profiles, Flyway baseline, `ProblemDetail` exception handler, correlation-id logging, Actuator health, Spotless, JaCoCo gate, ArchUnit rules (section 8), CI pipeline with gitleaks secret scan; confirm `.gitignore`, `.editorconfig`, `.gitattributes`, `CONTRIBUTING.md`, PR template and Dependabot config are present | `docker compose up` works; app boots and connects to all three; `./mvnw verify` runs ArchUnit and passes; CI green including the secret scan |
| 1 Schema + auth | Migrations for all tables (including `admin_audit_log`), register/login/refresh/logout, JWT filter, roles, seeded admin, login throttling, CORS allow-list, request size limit | Protected endpoints behave; refresh and revoke work; 6th failed login gets 429 |
| 2 Wallet + top-up | Balance summary with cache and after-commit eviction, top-up, paginated history (no N+1) | Top-up updates balance; cache evicted |
| 3 Transfer core | Ordered locking, rule validation, daily-limit sum, FAILED vs rollback semantics | Concurrency tests pass (conservation, no deadlock) |
| 4 Idempotency + rate limit | Redis store, payload hash, DB fallback, Lua limiter | Same-key parallel test = one debit; 6th request = 429 |
| 5 Admin | Lock/unlock, set limit, view all transactions with filters, audit row for every admin change, `GET /admin/audit-logs` | Cache evicted on admin change; non-admin gets 403; each admin change has exactly one audit row |
| 6 Messaging | Outbox relay, exchange + 2 queues + DLX/DLQ, idempotent consumers, retries | Poison message reaches DLQ; no duplicate audit rows |
| 7 Hardening | Fill test gaps, raise coverage, Redis-down tests, reconciliation test, k6 load test against section 13 targets, retention jobs (purge PUBLISHED outbox rows and expired refresh tokens), review all code against sections 8 and 9 | `mvn verify` green with coverage gate; load test results recorded in `docs/` |
| 8 Delivery | Dockerfile, app in compose, finalize `README.md` (replace all placeholders, verify every command, remove TODO markers, link `docs/architecture.md`), ADRs, Swagger annotations, Postman collection, Trivy image scan in CI, finalize `docs/runbook.md` with real metric names and commands | Fresh clone runs end to end with one command; image scan has no critical findings |

Build phase 3 before 4-6: the money logic is the riskiest part. Write the concurrency tests together with it.

## 12. Cross-cutting (enterprise hygiene)

- Observability: Actuator health/readiness, JSON logs with correlation id, Micrometer metrics (transfers by status, idempotency replays, DLQ depth).
- Config: everything from environment variables; `.env.example` committed, real secrets never.
- Quality: Spotless formatting, JaCoCo gate (~80% on service layer), ArchUnit.
- CI: GitHub Actions running `mvn verify` with Testcontainers and building the Docker image.
- Docker: multi-stage, non-root user, healthchecks, graceful shutdown.
- Docs: README with architecture overview, one ADR per decision in section 9, Postman collection.
- Resilience: explicit timeouts on DB, Redis and RabbitMQ calls.
- Supply chain and security scanning: Dependabot (Maven, GitHub Actions), gitleaks secret scan on every push, Trivy image scan once the Dockerfile exists.
- Repo hygiene: `.gitignore`, `.editorconfig`, `.gitattributes` (LF endings so `mvnw` works on Windows and Linux).
- Contribution conventions: `CONTRIBUTING.md` (branches, Conventional Commits, definition of done) and a PR template with a checklist.
- Operations: `docs/runbook.md` (DLQ messages, stuck outbox, Redis or RabbitMQ down, lock timeouts, wallet locked by mistake, balance discrepancy).

## 13. Non-functional requirements

Targets are measured in phase 7 with a k6 load test against the docker-compose stack on a development machine, then adjusted to what is realistic. Correctness targets are not negotiable.

| Area | Requirement |
|---|---|
| Correctness | Zero lost or duplicated money. Reconciliation invariant always holds (section 10). |
| Latency | Transfer p95 < 300 ms and p99 < 800 ms at 50 concurrent users across many wallets. |
| Throughput | At least 100 transfers/s sustained across many wallets. Transfers on one hot wallet serialize by design; require correctness and no errors, not speed. |
| Availability | Single instance. Safe to restart at any time; graceful shutdown finishes in-flight transactions; a crash loses no committed event (outbox). |
| Data retention | Transactions and audit logs kept indefinitely. Idempotency keys 24 h. PUBLISHED outbox rows purged after 7 days. Expired refresh tokens purged daily. |
| Security | BCrypt, password min length 8, login throttling, JWT secret >= 256 bits from the environment (rotation = restart with a new secret, which invalidates existing tokens), CORS allow-list, request size limit. |
| Privacy | No passwords, tokens or full request bodies in logs. Account numbers masked except the last 4 digits. |
| Observability | Correlation id on every request and log line, Micrometer metrics, health and readiness endpoints. |
| Maintainability | At least 80% line coverage on the service layer, ArchUnit green, one ADR per decision in section 9. |
| Portability | `docker compose up` works on Windows, macOS and Linux. |
