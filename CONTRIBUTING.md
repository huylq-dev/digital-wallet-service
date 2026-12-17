# Contributing

These conventions apply to everyone who changes this repository, including AI assistants. Even when working alone, use branches and pull requests: the PR is your review checkpoint.

## Before you start

- Read `README.md`, `docs/PROJECT_BRIEF.md` (the design and build plan) and `CLAUDE.md` (the coding rules).
- Work one phase at a time (brief section 11). Do not start the next phase until the current one's "done when" is met.

## Branches

- `main` is the release branch. `develop` is the integration branch and is created from `main`.
- Never commit or push directly to `main` or `develop`. Merge requests never target `main` from a working branch; they target `develop`.
- Create a working branch from `develop` for each piece of work, named `<what-is-done>/<description>` in lower-case kebab-case.
- Push only the working branch to `origin`. The merge request is created and merged manually by the maintainer.

| Prefix | Use for | Example |
|---|---|---|
| `feature/` | new functionality | `feature/create-new-module`, `feature/p3-transfer-core` |
| `enhancement/` | improving existing functionality | `enhancement/add-new-function` |
| `fix/` | bug fixes | `fix/update-data-type` |
| `docs/` | documentation only | `docs/runbook-dlq` |
| `chore/` | build, CI, dependencies | `chore/add-gitleaks` |

## Commit messages (Conventional Commits)

Format: `<type>(<scope>): <summary in the imperative, lower case, no period>`

| Type | Meaning |
|---|---|
| `feat` | new behavior |
| `fix` | bug fix |
| `test` | tests only |
| `refactor` | no behavior change |
| `docs` | documentation only |
| `chore` | tooling, dependencies |
| `ci` | CI pipeline |

Examples:

```
feat(transaction): lock wallets in id order during transfer
test(concurrency): add opposite-direction transfer deadlock test
fix(wallet): evict balance cache after commit
docs(adr): record outbox decision
```

Keep commits small and focused: one logical change each.

## Definition of done

A change is ready for review only when all of these are true:

- [ ] `./mvnw verify` passes locally (unit, integration, concurrency and architecture tests).
- [ ] `./mvnw spotless:apply` has been run; no formatting diff remains.
- [ ] New or changed behavior has tests. Money logic that touches locking, limits or idempotency has a concurrency test.
- [ ] Schema changes are a new Flyway migration. Applied migrations are never edited.
- [ ] No secrets, tokens or personal data in code, logs, tests or commit history.
- [ ] If a design decision was implemented or changed, the ADR in `docs/adr/` and `docs/PROJECT_BRIEF.md` are updated.
- [ ] Public API changes are reflected in the OpenAPI annotations and the README API overview.

## Pull requests

- Keep PRs small enough to review in one sitting.
- Fill in the PR template checklist honestly; remove items that do not apply and say why.
- CI must be green before merging (build, tests, secret scan).
- Prefer squash-merge with a Conventional Commit title.

## Code rules in short

The full list is in `CLAUDE.md`. The ones reviewers check most often: money is `BigDecimal`; layers and package dependencies follow brief section 8 (ArchUnit enforces them); controllers use DTOs, never entities; the sender of a transfer comes from the JWT; wallets are locked in id order; caches are evicted after commit; events go through the outbox.
