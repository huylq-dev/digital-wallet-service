# Progress

Where the build stands. Read this first in a new session or on a new machine, then `CLAUDE.md` and `PROJECT_BRIEF.md`. Update it whenever a phase moves, in the same branch as the work.

Last updated: 2026-12-17

## Phase status (brief section 11)

| Phase | Status | Notes |
|---|---|---|
| 0 Foundation | Built, CI green, **not yet merged into `develop`** | Branch `chore/p0-foundation`. See open checks below. |
| 1 Schema + auth | Planned, not started | Plan below. Branch `feature/p1-schema-and-auth` from `develop` after Phase 0 is merged. |
| 2 to 8 | Not started | |

## Phase 0: what exists

- Maven wrapper (script-only, no jar) and `pom.xml`: Spring Boot 3.5.16, Java 21, Spotless (google-java-format), JaCoCo, failsafe (`*IT` run in `verify`).
- Profiles `dev` (reads git-ignored `.env`, readable logs), `test`, `prod` (environment only, JSON logs). No secret has a default value.
- `docker-compose.yml` with Postgres 16, Redis 7, RabbitMQ 3.13 and healthchecks; `.env.example`.
- Flyway `V1__baseline.sql`, intentionally empty. Never edit it; Phase 1 starts at V2.
- `common`: `ErrorCode`, `BusinessException`, `GlobalExceptionHandler` (RFC 7807 with stable `code` and `correlationId`), `CorrelationIdFilter`.
- `config`: `AppProperties`, `ClockConfig` (injected `Clock`, zone `Asia/Ho_Chi_Minh`), placeholder `SecurityConfig` (only health is public, rest answers 401; replaced in Phase 1).
- Tests: 27 unit and architecture tests, plus `ApplicationStartsIT` (Testcontainers).
- CI (`.github/workflows/ci.yml`, runs on every branch push): `Build and test` (`./mvnw verify`), `Secret scan (gitleaks)`, `Compose and profiles smoke test` (compose healthchecks, dev and prod profile boot, Flyway V1 applied).

### Deviations from the brief

- JSON logs use Spring Boot's built-in structured logging instead of `logback-spring.xml`.
- ArchUnit allows `config` to touch Redis and RabbitMQ (brief puts `RabbitConfig` and `RedisConfig` there). Two extra rules: no direct `now()` calls, no `double`/`float` money fields.
- `archunit.properties` lets rules over not-yet-existing packages pass; remove it once features exist if empty rules should fail.
- JaCoCo service-layer gate is 0% for now. Raise to 0.80 in Phase 3.
- No `maven-wrapper.jar` is committed (script-only wrapper).

### Open checks before Phase 0 is fully done

- [ ] Confirm `ApplicationStartsIT` shows 4 passing tests in the `Build and test` CI log.
- [ ] `docker compose up` on a Windows machine with Docker Desktop (verified only on the CI Linux runner).
- [ ] Merge `chore/p0-foundation` into `develop` (done manually by the maintainer).
- [ ] Optional: add the three CI job names as required status checks in the ruleset.

## Phase 1: approved plan

Scope is `docs/PHASE_PROMPTS.md` Phase 1. Start in plan mode. Decisions already made, do not re-ask:

- **Branch:** `feature/p1-schema-and-auth`, created from `develop`.
- **JWT:** Spring built-in Nimbus (`spring-boot-starter-oauth2-resource-server`), HS256, secret of at least 32 bytes from env `JWT_SECRET`. Access token 15 min, refresh 7 days.
- **Seeded admin:** a migration inserts `admin` (role ADMIN, no wallet) with an unusable password hash. On startup an `ApplicationRunner` sets the BCrypt hash from env `ADMIN_INITIAL_PASSWORD` if still unset. No password in git. Update brief section 4 item 7.
- **Register creates the wallet** via an in-process `UserRegistered` Spring event; a listener in the `wallet` package creates the ACTIVE wallet synchronously in the same DB transaction. `auth` must never depend on `wallet`. Note this pattern in `docs/architecture.md` and CLAUDE.md.
- **Login throttle:** Redis counter in the `ratelimit` package (Lua script), 5 failures per username per 15 min, so the 6th gets 429 with `Retry-After`. Fails open if Redis is down.
- **Refresh tokens:** random 256-bit, only the SHA-256 hash stored, rotated on use. Reusing a revoked token returns 401 and revokes all of that user's tokens.
- **Migrations V2 to V7:** users and wallets, transactions, messaging tables, refresh_tokens, admin_audit_log (append-only trigger), seed admin.
- **Error codes:** 409 `USERNAME_TAKEN`, 401 `INVALID_CREDENTIALS`, 429 `RATE_LIMITED`. Usernames stored lower-case, password 8 to 72 chars.
- **Defaults:** daily limit 50,000,000, account number 10 random digits.
- **Also in scope:** request body size limit (413), CORS allow-list from config, log masking helper, tests including parallel registers with the same username (one wins, one gets 409).
- **Done when:** protected endpoints behave (401/403/200), refresh and revoke work, the 6th failed login gets 429.

## Working agreements (also in CLAUDE.md and CONTRIBUTING.md)

- `main` and `develop` are protected by a GitHub ruleset; never push to them directly.
- Working branches are `<feature|enhancement|fix|docs|chore>/<description>`, created from `develop`.
- Commit locally; ask before every push; never open or merge a pull request (the maintainer does that).
- One phase per session. Do not start the next phase until the current one's "done when" is met and `./mvnw verify` is green.

## Local environment notes

- Java 21 and Docker are needed for `./mvnw verify`. On a machine with only JDK 17, `./mvnw -Djava.version=17 -DskipITs verify` runs the unit and architecture tests; integration tests then run only in CI.
- On a network that intercepts TLS, Maven may need `MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT`.
- Dependabot runs on `main` failed before Phase 0 existed there; expect them to clear after the merge.
