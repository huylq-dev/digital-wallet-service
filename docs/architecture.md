# Architecture

Diagrams for the wallet service. Each diagram is shown as an image (`docs/images/*.svg`, with `.png` copies) so it displays in any viewer; the Mermaid source is kept below each image so it can be edited. Keep this file in sync when the design changes (see also `PROJECT_BRIEF.md` and the ADRs in `docs/adr/`).

## 1. System overview

![System overview](images/01-system-overview.svg)


One Spring Boot application with three backing services. PostgreSQL is the source of truth for all money; Redis and RabbitMQ are helpers, so losing either never loses or duplicates money.

<details><summary>Mermaid source (edit this, then re-export)</summary>

```mermaid
flowchart TB
  Client["Client<br/>Swagger, Postman"] --> Sec

  subgraph API["Spring Boot service - request path"]
    direction LR
    Sec["Security<br/>JWT + rate limiter"] --> Ctl["Controllers<br/>REST API"] --> Svc["Services<br/>business rules"] --> Repo["Repositories<br/>Spring Data"]
  end

  subgraph ASYNC["Spring Boot service - async messaging"]
    direction LR
    Relay["Outbox relay<br/>poll + publish"]
    Cons["Consumers<br/>notification + audit"]
  end

  Redis[("Redis<br/>idempotency, cache, rate limit")]
  PG[("PostgreSQL<br/>source of truth")]
  MQ{{"RabbitMQ<br/>fan-out + DLQ"}}

  Sec --> Redis
  Svc --> Redis
  Repo --> PG
  Relay --> PG
  Relay --> MQ
  MQ --> Cons
  Cons --> PG
```

</details>

## 2. Transfer workflow

![Transfer workflow](images/02-transfer-workflow.svg)


<details><summary>Mermaid source (edit this, then re-export)</summary>

```mermaid
flowchart TD
  A["POST /transfers + Idempotency-Key"] --> B["Auth + rate limit"]
  B -->|exceeded| X1["429 rejected"]
  B --> C["Idempotency check<br/>Redis first, DB unique key"]
  C -->|key seen| X2["Replay saved result<br/>no second debit"]
  C -->|in flight| X3["409 conflict"]
  C -->|new key| D["BEGIN TX<br/>lock both wallets, lowest id first"]
  D -->|lock timeout or crash| X4["Rollback, nothing recorded<br/>503/504, key released"]
  D --> E{"Rules pass?<br/>wallets ACTIVE, funds, daily limit"}
  E -->|no| F["Insert FAILED + reason<br/>balances unchanged"]
  E -->|yes| G["Debit, credit<br/>insert SUCCESS"]
  F --> H["Insert outbox event"]
  G --> H
  H --> I["COMMIT"]
  I --> J["After commit<br/>evict cache, store idempotency result"]
  J --> K["Respond to client<br/>200, or 422 if FAILED"]
  K -.-> L["Outbox relay publishes event async"]
```

</details>

Failure semantics:
- Business failure (locked wallet, insufficient balance, daily limit exceeded): FAILED row is committed, no balance changes, result replayed for the same key.
- Technical failure (timeout, crash): everything rolls back, nothing is recorded, the key is released and the client retries with the same key.

## 3. Messaging topology

![Messaging topology](images/03-messaging-topology.svg)


<details><summary>Mermaid source (edit this, then re-export)</summary>

```mermaid
flowchart LR
  OB[("outbox_event")] --> Relay["Outbox relay<br/>publisher confirms"]
  Relay --> EX{{"transaction.events<br/>fan-out exchange"}}
  EX --> NQ["notification.queue"] --> NC["Notification consumer"]
  EX --> AQ["audit.queue"] --> AC["Audit consumer"]
  NQ -.->|3 retries failed| NDLQ["notification DLQ"]
  AQ -.->|3 retries failed| ADLQ["audit DLQ"]
  NC --> PE[("processed_event<br/>idempotent consumer")]
  AC --> AL[("audit_log<br/>unique event_id")]
```

</details>

- The event row is written in the same DB transaction as the money movement (transactional outbox), so an event is never lost or published for a rolled-back transaction.
- Consumers use manual ack. Duplicate deliveries are ignored via `processed_event` / the unique `event_id`.

## 4. Data model

![Data model](images/04-data-model.svg)


<details><summary>Mermaid source (edit this, then re-export)</summary>

```mermaid
erDiagram
  USERS ||--o| WALLETS : owns
  USERS ||--o{ TRANSACTIONS : initiates
  USERS ||--o{ REFRESH_TOKENS : has
  USERS ||--o{ ADMIN_AUDIT_LOG : performs
  WALLETS |o--o{ TRANSACTIONS : sends
  WALLETS ||--o{ TRANSACTIONS : receives
  TRANSACTIONS ||--o| OUTBOX_EVENT : emits
  OUTBOX_EVENT ||--o{ AUDIT_LOG : "consumed into"

  USERS {
    bigint id PK
    string username UK
    string password_hash
    string role "ADMIN or USER"
    timestamp created_at
  }
  WALLETS {
    bigint id PK
    string account_no UK
    bigint user_id FK
    decimal balance "never below 0"
    decimal daily_limit
    string status "ACTIVE or LOCKED"
    bigint version
    timestamp updated_at
  }
  TRANSACTIONS {
    bigint id PK
    string transaction_no UK
    bigint initiated_by FK
    string idempotency_key "unique with initiated_by"
    string payload_hash
    string type "TOPUP or TRANSFER"
    string sender_acc_no "null for top-up"
    string receiver_acc_no
    decimal amount
    string status "SUCCESS or FAILED"
    string failure_reason
    string remarks
    timestamp submitted_at
    timestamp executed_at
  }
  OUTBOX_EVENT {
    uuid event_id PK
    bigint transaction_id FK
    string payload
    string status "NEW or PUBLISHED"
    timestamp created_at
    timestamp published_at
  }
  AUDIT_LOG {
    uuid event_id PK
    string transaction_no
    string payload
    timestamp created_at
  }
  PROCESSED_EVENT {
    uuid event_id PK
    string consumer PK
    timestamp processed_at
  }
  REFRESH_TOKENS {
    bigint id PK
    bigint user_id FK
    string token_hash
    timestamp expires_at
    boolean revoked
  }
  ADMIN_AUDIT_LOG {
    bigint id PK
    bigint admin_user_id FK
    string action "LOCKED, UNLOCKED, LIMIT_CHANGED"
    string target_account_no
    string old_value
    string new_value
    timestamp created_at
  }
```

</details>

Notes:
- Account numbers on `transactions` are plain columns (no JPA relations) to avoid N+1 queries in history.
- `admin_audit_log` is append-only for the application: one row per admin lock, unlock or limit change, written in the same transaction as the change.
- Indexes: `transactions(sender_acc_no, status, executed_at)`, `transactions(receiver_acc_no, executed_at)`, unique `(initiated_by, idempotency_key)`.

## 5. Package dependencies

![Package dependencies](images/05-package-dependencies.svg)


<details><summary>Mermaid source (edit this, then re-export)</summary>

```mermaid
flowchart LR
  admin --> wallet
  admin --> transaction
  transaction --> wallet
  wallet --> auth
  transaction --> idempotency
  transaction --> messaging
  ratelimit
  common
```

</details>

`wallet` must not depend on `transaction`. `auth` must not depend on `wallet`: when a user registers, `auth` publishes an in-process `UserRegistered` event (a record in `auth.event`) and a plain `@EventListener` in `wallet.service` creates the wallet inside the same transaction. Only `messaging` talks to RabbitMQ; only `idempotency`, `ratelimit` and the balance cache in `wallet` talk to Redis. These rules are enforced by ArchUnit tests.

## Re-exporting the images

After editing a Mermaid block, save it as `NN-name.mmd` and export:

```bash
npx @mermaid-js/mermaid-cli -i 01-system-overview.mmd -o docs/images/01-system-overview.svg -b white
npx @mermaid-js/mermaid-cli -i 01-system-overview.mmd -o docs/images/01-system-overview.png -b white -s 2
```
