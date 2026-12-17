## What and why

<!-- One or two sentences: what changes and which phase or issue it belongs to. -->

## How it was tested

<!-- Tests added or changed, and anything verified manually. -->

## Checklist

- [ ] `./mvnw verify` passes (unit, integration, concurrency, architecture)
- [ ] `./mvnw spotless:apply` run, no formatting diff
- [ ] Tests added for new behavior; concurrency test added if locking, limits or idempotency changed
- [ ] Schema change is a new Flyway migration (no applied migration edited)
- [ ] No secrets, tokens or personal data in code, logs or tests
- [ ] ADR and `docs/PROJECT_BRIEF.md` updated if a design decision changed
- [ ] OpenAPI annotations and README API overview updated if the API changed
- [ ] Follows the dependency rules in brief section 8 (ArchUnit green)

## Notes for the reviewer

<!-- Risky areas, trade-offs, follow-ups, anything that deviates from the brief. -->
