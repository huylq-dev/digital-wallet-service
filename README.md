# Wallet Service

A digital wallet backend: users top up and transfer money between wallets, admins manage wallet status and daily limits. Built with Spring Boot, PostgreSQL, Redis and RabbitMQ, with a focus on **correct balances under concurrent requests**, idempotent requests and reliable event delivery.

> Demo / learning project. No real money is involved; top-ups are simulated.

<!-- TODO (phase 8): confirm every command and URL below against the running app, then delete the TODO markers. -->

## Features

- Register / login with JWT (access + refresh tokens), roles `ADMIN` and `USER`
- Top up a wallet and transfer money to another wallet
- Transfer rules: both wallets ACTIVE, amount > 0, enough balance, daily limit not exceeded
- Transaction history with pagination; cached balance summary
- Admin: lock/unlock wallets, set daily limit, view all transactions
- Idempotent money requests via the `Idempotency-Key` header (safe retries)
- Rate limit: 5 transfer requests per 10 seconds per user
- Async `TransactionEvent` via RabbitMQ (notification + audit consumers, retry, dead-letter queue)

## Tech stack

Java 21, Spring Boot 3, Spring Data JPA, PostgreSQL, Flyway, Spring Security + JWT, Redis, RabbitMQ, springdoc-openapi, JUnit 5, Mockito, Testcontainers.

## Quick start

Prerequisites: Docker and Docker Compose. (For local development without Docker for the app: JDK 21.)

```bash
cp .env.example .env          # review values; never commit real secrets
docker compose up --build     # app + PostgreSQL + Redis + RabbitMQ
```

| What | URL |
|---|---|
| API base | `http://localhost:<APP_PORT>/api/v1` |
| Swagger UI | `http://localhost:<APP_PORT>/swagger-ui.html` |
| Health | `http://localhost:<APP_PORT>/actuator/health` |
| RabbitMQ console | `http://localhost:15672` |

Local seeded admin (change for anything beyond local use): `<ADMIN_USERNAME>` / `<ADMIN_PASSWORD>`

## Try it

A Postman collection is in `docs/postman/`. The same flow with curl:

```bash
# 1. Register two users (each gets a wallet)
# 2. Log in and copy the access token
# 3. Top up
curl -X POST http://localhost:<APP_PORT>/api/v1/wallets/me/top-ups \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Idempotency-Key: <UUID>" \
  -H "Content-Type: application/json" \
  -d '{"amount": 100000}'

# 4. Transfer to another wallet
curl -X POST http://localhost:<APP_PORT>/api/v1/transfers \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Idempotency-Key: <UUID>" \
  -H "Content-Type: application/json" \
  -d '{"receiverAccountNo": "<ACCOUNT_NO>", "amount": 25000}'

# 5. Repeat step 4 with the same Idempotency-Key: same response, no second debit
```

## Architecture

![System overview](docs/images/01-system-overview.svg)

More diagrams (transfer workflow, messaging, data model): [`docs/architecture.md`](docs/architecture.md).

- **PostgreSQL** is the source of truth for all money.
- **Redis** holds idempotency keys (24h TTL), the balance summary cache and rate-limit counters. Losing it never loses or duplicates money.
- **RabbitMQ** carries transaction events through a fan-out exchange to notification and audit queues.

### Transfer flow

1. JWT check and rate limit
2. Idempotency check (replay the stored result for a repeated key)
3. In one DB transaction: lock both wallets (ordered by id), validate rules, debit, credit, save the transaction and an outbox event
4. After commit: evict balance cache, store the idempotency result
5. An outbox relay publishes the event to RabbitMQ

## Design highlights

- **Concurrency:** pessimistic row locks acquired in a fixed order (no deadlocks), daily limit checked under the sender's lock.
- **Failure semantics:** business failures (locked wallet, insufficient balance, daily limit) are saved as FAILED transactions with a reason and return `422`; technical failures roll back, record nothing and can be retried with the same key.
- **Idempotency:** Redis for fast replay, a database unique constraint as the real guard.
- **Reliable events:** transactional outbox, publisher confirms, idempotent consumers, 3 retries then dead-letter queue.

Decisions are documented in [`docs/adr/`](docs/adr/).

## API overview

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| User | `GET /wallets/me`, `POST /wallets/me/top-ups`, `POST /transfers`, `GET /transactions`, `GET /transactions/{no}` |
| Admin | `GET /admin/wallets`, `PATCH /admin/wallets/{acc}/status`, `PATCH /admin/wallets/{acc}/daily-limit`, `GET /admin/transactions`, `GET /admin/audit-logs` |

Errors use RFC 7807 problem details with a stable `code`: `400` validation, `401/403` auth, `404` not found, `409` request in flight, `422` business failure or key reuse, `429` rate limit, `503/504` timeout.

Full interactive docs: Swagger UI (see Quick start).

## Configuration

All settings come from environment variables (see `.env.example`).

| Variable | Purpose | Default |
|---|---|---|
| `<APP_PORT>` | HTTP port | `<8080>` |
| `<DB_URL>`, `<DB_USER>`, `<DB_PASSWORD>` | PostgreSQL connection | |
| `<REDIS_HOST>`, `<REDIS_PORT>` | Redis connection | |
| `<RABBITMQ_HOST>`, `<RABBITMQ_USER>`, `<RABBITMQ_PASSWORD>` | RabbitMQ connection | |
| `<JWT_SECRET>` | Token signing key (required, no default) | |
| `<JWT_ACCESS_TTL>`, `<JWT_REFRESH_TTL>` | Token lifetimes | `15m`, `7d` |
| `<DEFAULT_DAILY_LIMIT>` | Daily limit for new wallets | |
| `<APP_TIMEZONE>` | Defines "today" for the daily limit | `Asia/Ho_Chi_Minh` |

## Running the tests

```bash
./mvnw verify      # unit + integration + concurrency tests (Docker must be running)
```

- Unit tests: transfer rules, one test per failure reason
- Integration tests: full flow against real PostgreSQL, Redis and RabbitMQ via Testcontainers
- Concurrency tests: parallel transfers keep total money constant, no deadlocks, same idempotency key yields one debit
- Architecture tests: layer and feature dependency rules (ArchUnit)

## Project structure

```
src/main/java/com/example/wallet/
  config/  common/  auth/  wallet/  transaction/  admin/  idempotency/  ratelimit/  messaging/
src/main/resources/db/migration/    Flyway migrations
docs/                                ADRs, architecture notes, Postman collection
```

Package-by-feature with layers inside (controller, service, repository). See `docs/PROJECT_BRIEF.md` for the full design.

## Development

```bash
docker compose up -d postgres redis rabbitmq   # infra only
./mvnw spring-boot:run                         # run the app locally
./mvnw spotless:apply                          # format code
```

## Contributing and operations

- Branch, commit and PR conventions: [`CONTRIBUTING.md`](CONTRIBUTING.md)
- What to do when something breaks (DLQ, stuck outbox, Redis down, ...): [`docs/runbook.md`](docs/runbook.md)

## License

<!-- TODO: choose a license or remove this section -->
