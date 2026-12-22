# Progress

Where the build stands. Read this first in a new session or on a new machine, then `CLAUDE.md` and `PROJECT_BRIEF.md`. Update it whenever a phase moves, in the same branch as the work.

Last updated: 2026-12-18

## Phase status (brief section 11)

| Phase | Status | Notes |
|---|---|---|
| 0 Foundation | Done, merged into `develop` (PR #1) | See "Phase 0: what exists". |
| 1 Schema + auth | Built on `feature/p1-schema-and-auth`, `./mvnw verify` and CI green, **pushed, not yet merged into `develop`** | See "Phase 1: what exists" and the open checks below. |
| 2 to 8 | Not started | Phase 2 branch is `feature/p2-wallet-and-topup` from `develop` after Phase 1 is merged. |

## Phase 0: what exists

- Maven wrapper (script-only, no jar) and `pom.xml`: Spring Boot 3.5.16, Java 21, Spotless (google-java-format), JaCoCo, failsafe (`*IT` run in `verify`).
- Profiles `dev` (reads git-ignored `.env`, readable logs), `test`, `prod` (environment only, JSON logs). No secret has a default value.
- `docker-compose.yml` with Postgres 16, Redis 7, RabbitMQ 3.13 and healthchecks; `.env.example`.
- Flyway `V1__baseline.sql`, intentionally empty. Never edit it.
- `common`: `ErrorCode`, `BusinessException`, `GlobalExceptionHandler` (RFC 7807 with stable `code` and `correlationId`), `CorrelationIdFilter`.
- `config`: `AppProperties`, `ClockConfig` (injected `Clock`, zone `Asia/Ho_Chi_Minh`).
- CI (`.github/workflows/ci.yml`, runs on every branch push): `Build and test` (`./mvnw verify`), `Secret scan (gitleaks)`, `Compose and profiles smoke test` (compose healthchecks, dev and prod profile boot, Flyway baseline applied).

### Deviations from the brief (phase 0)

- JSON logs use Spring Boot's built-in structured logging instead of `logback-spring.xml`.
- ArchUnit allows `config` to touch Redis and RabbitMQ (brief puts `RabbitConfig` and `RedisConfig` there). Two extra rules: no direct `now()` calls, no `double`/`float` money fields.
- `archunit.properties` lets rules over not-yet-existing packages pass (`transaction`, `admin`, `idempotency`, `messaging` still do not exist); remove it once all features exist if empty rules should fail.
- JaCoCo service-layer gate is 0% for now. Raise to 0.80 in Phase 3.
- No `maven-wrapper.jar` is committed (script-only wrapper).

## Phase 1: what exists

- **Schema** (`V2` to `V7`): `users`, `wallets`, `transactions`, `outbox_event`, `audit_log`, `processed_event`, `refresh_tokens`, `admin_audit_log` (append-only trigger blocks UPDATE, DELETE and TRUNCATE) and the seeded `admin` user (role ADMIN, no wallet, placeholder hash `!unusable`). Only `users`, `wallets` and `refresh_tokens` are used by code so far. No foreign keys on account numbers (hot-wallet row locks).
- **Auth** (`/api/v1/auth/register|login|refresh|logout`): BCrypt passwords, HS256 access tokens (15 min) issued by `JwtService` and validated by Spring's resource server (no custom JWT filter), single-use refresh tokens (random 256 bits, only the SHA-256 hash stored). Reusing a revoked refresh token returns 401 and revokes every token of that user; this relies on `noRollbackFor` in `RefreshTokenService.rotate`.
- **Seeded admin**: `AdminPasswordInitializer` replaces the placeholder hash with the BCrypt of `ADMIN_INITIAL_PASSWORD` at startup. Empty value: warning, admin stays unusable. Too short or over 72 bytes: startup fails.
- **Wallet on register**: `auth` publishes `UserRegistered`; `wallet.service.UserRegisteredListener` creates the ACTIVE wallet (limit 50,000,000, 10-digit account number) in the same transaction.
- **Login throttle**: `ratelimit.LoginThrottle`, atomic Lua counter in Redis, 5 attempts per username per 15 min, the 6th gets 429 with `Retry-After`, success clears the counter, fails open if Redis is down.
- **Hardening**: security chain with ProblemDetail 401 and 403 bodies, `/api/v1/admin/**` needs ADMIN, request body limit (413, default 16 KB), CORS allow-list from `CORS_ALLOWED_ORIGINS` (wildcards refused at startup), `LogMasker`, credential records redact `toString()`.
- **Config**: `JWT_SECRET` (at least 32 bytes, required), `ADMIN_INITIAL_PASSWORD`, `CORS_ALLOWED_ORIGINS` in `.env.example`.
- **Tests**: 90 unit and architecture tests; integration tests share one set of Testcontainers (`AbstractIntegrationTest`): schema, auth flows, token and role security, HTTP hardening, parallel same-username register (one wins), registration rollback, and a check that no password, token or secret reaches the log. Role checks use two test-only endpoints in `src/test` (`/api/v1/me/ping`, `/api/v1/admin/ping`).

### Choices and deviations (phase 1)

- Usernames are 3 to 32 characters of `[A-Za-z0-9._-]`, stored lower-case. Passwords are 8 to 72 characters and at most 72 UTF-8 bytes.
- `/auth/logout` is public and takes the refresh token in the body, so a user whose access token expired can still log out. It always returns 204.
- Register returns `{userId, username}`; the account number is read through the wallet endpoints in Phase 2.
- The throttle counts attempts and is cleared on success. Anyone can lock a known username out for 15 minutes with 5 bad attempts (the spec asks for a per-username throttle).
- Added error codes beyond the three in the plan: `INVALID_REFRESH_TOKEN` (401) and `PAYLOAD_TOO_LARGE` (413). `USERNAME_TAKEN` (409), `INVALID_CREDENTIALS` (401) and `RATE_LIMITED` (429) as planned.
- A client sending the same refresh token twice in parallel loses all its sessions (reuse detection). Standard trade-off.
- The 10-digit account number is existence-checked up to 5 times; a collision between two parallel registrations would fail one of them instead of creating a duplicate.
- No ADR was needed: none of the brief section 9 concurrency decisions is implemented yet.

### Open checks before Phase 1 is fully done

- [x] Push `feature/p1-schema-and-auth` and confirm the three CI jobs are green (CI #8, commit `809e13b`). The first run flagged two test-password literals in `NoSecretsInLogsIT`; the test now generates them at runtime and `.gitleaksignore` lists the two historic findings by fingerprint.
- [ ] Merge into `develop` (done manually by the maintainer).
- [x] `docker compose up` and a manual register, login, refresh and logout run on a Windows machine with Docker Desktop (done; the whole flow behaved as expected).

## Phase 2: next

Scope is `docs/PHASE_PROMPTS.md` Phase 2: `GET /wallets/me` with a Redis cache-aside balance summary evicted after commit, top-up behind `PaymentProvider`, paginated history without N+1. Start in plan mode.

## Working agreements (also in CLAUDE.md and CONTRIBUTING.md)

- `main` and `develop` are protected by a GitHub ruleset; never push to them directly.
- Working branches are `<feature|enhancement|fix|docs|chore>/<description>`, created from `develop`.
- Commit locally; ask before every push; never open or merge a pull request (the maintainer does that).
- One phase per session. Do not start the next phase until the current one's "done when" is met and `./mvnw verify` is green.

## Local environment notes

- Java 21 and Docker are needed for `./mvnw verify`. On Windows, start Docker Desktop first (`docker desktop start`); without it every `*IT` fails with "Could not find a valid Docker environment". On a machine with only JDK 17, `./mvnw -Djava.version=17 -DskipITs verify` runs the unit and architecture tests; integration tests then run only in CI.
- On a network that intercepts TLS, Maven may need `MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT`.
- To run the app locally: copy `.env.example` to `.env`, then `docker compose up -d postgres redis rabbitmq` and `./mvnw spring-boot:run`.
