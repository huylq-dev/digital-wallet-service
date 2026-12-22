# Wallet Service

Spring Boot backend for a digital wallet (top-up, transfer, admin controls). Learning project built to enterprise standards. Balances must always be correct under concurrency.

Full spec, design and build plan: @docs/PROJECT_BRIEF.md (read it before writing code).

## Commands

- Start infra: `docker compose up -d postgres redis rabbitmq`
- Run app: `./mvnw spring-boot:run`
- Build and test everything: `./mvnw verify` (integration tests use Testcontainers, Docker must be running)
- Format: `./mvnw spotless:apply`

## Rules

- Money is `BigDecimal` and `NUMERIC(19,2)`. Never `double`/`float`.
- Schema changes only through Flyway migrations in `src/main/resources/db/migration`. Never use `ddl-auto`. Never edit a migration that has already been applied or committed; add a new one.
- Package by feature, layers inside (controller -> service -> repository). Follow the dependency rules in the brief section 8; ArchUnit enforces them.
- Controllers use record DTOs. Entities never leave the service layer.
- Add an interface only at a real seam (`PaymentProvider`, `IdempotencyStore`, `RateLimiter`, `TransactionEventPublisher`). Otherwise use plain classes. Inject `java.time.Clock`, never call `now()` directly.
- The sender of a transfer comes from the JWT, never from the request body.
- Lock wallets with `SELECT ... FOR UPDATE` ordered by id ascending. Validation reads the DB under lock, never the cache.
- Business failures commit a FAILED transaction row; technical failures roll back and record nothing (brief section 4, item 8).
- Evict caches after commit, never before.
- Publish events through the outbox table, never directly from the service.
- Errors use `ProblemDetail` with a stable error code. No stack traces or entity internals in responses.
- Secrets come from environment variables only. Never commit them. Do not commit `.claude/settings.local.json`.
- Never log passwords, tokens or full request bodies; mask account numbers except the last 4 digits.
- Every admin state change (lock, unlock, daily-limit change) writes an `admin_audit_log` row in the same transaction.
- Git flow: `main` is the release branch and `develop` (created from `main` by the user) is the integration branch. Never commit or push directly to `main` or `develop`, and never force-push either.
- Every piece of work goes on a working branch named `<what-is-done>/<description>` (`feature/`, `enhancement/`, `fix/`, `docs/`, `chore/`; for example `fix/update-data-type`), always created from `develop`.
- Commit locally as you go, but ask the user and wait for an explicit yes before every `git push`, even to a working branch.
- Only ever push the working branch to `origin`. Never open a pull request or merge anything: the user creates the merge request and merges it manually. Say when a branch is ready for review instead.
- Commits follow Conventional Commits; branch names follow CONTRIBUTING.md. Do not weaken the ArchUnit, Spotless or coverage rules to make a build pass.

## Patterns (use these; ask before introducing others)

- Layered architecture per feature; DTO at the boundary, entities stay in the service layer
- Repository: Spring Data interfaces only
- Ports and adapters only at real seams: PaymentProvider, IdempotencyStore, RateLimiter, TransactionEventPublisher
- Transactional outbox for events; idempotent consumer (processed_event / unique event_id)
- Idempotency-key wrapper around the money endpoints
- Pessimistic locking with ordered acquisition (lowest wallet id first)
- Cache-aside with eviction after commit (TransactionSynchronization)
- Transfer rules as small ordered validator steps in TransferValidator; no rule engine
- Constructor injection only; no field @Autowired; no static mutable state
- In-process domain event for cross-feature reactions that must share a transaction (`UserRegistered`: `auth` publishes, a plain `@EventListener` in `wallet` creates the wallet); the event lives in the publisher's package and `auth` never depends on `wallet`
- Avoid: business logic in controllers, god services, Lombok @Data on entities, custom frameworks, CQRS, event sourcing, hexagonal/DDD restructuring

## Workflow

- Build one phase at a time (brief section 11). Start each phase in plan mode; ready-made prompts are in docs/PHASE_PROMPTS.md. Do not start the next phase until the current one's "done when" is met and `./mvnw verify` is green.
- Any change to money logic needs a test, including a concurrency test when it touches locking, limits or idempotency.
- When a design decision from brief section 9 is implemented, add or update its ADR in `docs/adr/`.
- If the spec in the brief is ambiguous or conflicts with what you find, stop and ask instead of guessing.
