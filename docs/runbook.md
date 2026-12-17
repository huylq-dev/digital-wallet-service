# Runbook

What to do when something goes wrong with the wallet service. This is a skeleton written during design: **in phase 8, verify every command, endpoint and metric name against the running system and replace guesses.**

Conventions: queue names and tables are those in `docs/PROJECT_BRIEF.md`. The RabbitMQ management console is at `http://localhost:15672`. Every request and log line carries a correlation id; start any investigation by finding it.

## Quick diagnosis

| Symptom | Likely cause | Go to |
|---|---|---|
| Messages piling up in a `*.dlq` queue | A consumer keeps failing | 1 |
| Events missing in audit/notification, no errors | Outbox relay stuck or RabbitMQ down | 2, 4 |
| Transfers return 503/504 | DB lock timeouts or slow DB | 5 |
| Rate limiting or idempotency behaving oddly | Redis down | 3 |
| A user says their wallet is wrongly locked | Admin action | 6 |
| A user disputes a transfer or says it happened twice | Idempotency / history lookup | 7 |
| Balances do not add up | Possible data problem | 8 |

## 1. Messages in a dead-letter queue (DLQ)

Meaning: a consumer failed 3 times for the message and it was rejected without requeue.

1. In the RabbitMQ console, open the DLQ and read the message (the payload has `eventId` and `transactionNo`).
2. Find the cause in the app logs by searching for the `eventId`.
3. Fix the cause (bug, bad data, downstream outage).
4. Move or republish the messages back to the main queue (`notification.queue` or `audit.queue`). Consumers are idempotent (`processed_event` / unique `event_id`), so replaying is safe.
5. If a message can never succeed, record the `eventId` and reason in the incident notes, then purge it.

## 2. Outbox rows stuck in NEW

Meaning: committed transactions whose events were not published.

```sql
SELECT event_id, transaction_id, created_at
FROM outbox_event
WHERE status = 'NEW' AND created_at < now() - interval '5 minutes'
ORDER BY created_at;
```

1. Check that the application is running and the relay's scheduled job is enabled (logs, health endpoint).
2. Check RabbitMQ is reachable (section 4).
3. Once the cause is fixed the relay publishes the backlog on its next run; no manual action on rows is needed. Do not edit rows by hand.

## 3. Redis is down

Expected behavior by design: no money is lost or duplicated.

- Rate limiting fails open (requests are not limited).
- Idempotency falls back to the database unique constraint `(initiated_by, idempotency_key)`; replays are rebuilt from the stored transaction.
- The balance summary cache is bypassed (reads go to the database); expect higher DB load.
- Login throttling fails open.

Action: restore Redis. After it returns, cached balances may be stale for up to the safety TTL; if in doubt, flush the `wallet:summary:*` keys.

## 4. RabbitMQ is down

Expected behavior by design: transfers keep working; events accumulate in `outbox_event` as NEW and are published after RabbitMQ returns (section 2). Action: restore RabbitMQ, then confirm the backlog drains.

## 5. Transfers returning 503/504 (lock or DB timeouts)

1. Look for long-running transactions:

```sql
SELECT pid, state, now() - xact_start AS running_for, wait_event_type, left(query, 120) AS query
FROM pg_stat_activity
WHERE xact_start IS NOT NULL
ORDER BY xact_start;
```

2. Check the connection pool metrics and DB CPU/IO.
3. A single hot wallet receiving many transfers serializes by design; confirm whether the failing requests all target one wallet.
4. Clients may retry with the same `Idempotency-Key`; nothing was recorded for a timed-out request, so the retry is safe.

## 6. Wallet locked by mistake

1. As an ADMIN, call `PATCH /api/v1/admin/wallets/{accountNo}/status` with `ACTIVE`.
2. Check `GET /api/v1/admin/audit-logs` to see who locked it and when. Every admin change has an audit row.

## 7. Disputed or duplicated transfer

Look the transaction up by its number or by the idempotency key:

```sql
SELECT transaction_no, type, status, failure_reason, sender_acc_no, receiver_acc_no, amount, submitted_at, executed_at
FROM transactions
WHERE transaction_no = :transactionNo
   OR (initiated_by = :userId AND idempotency_key = :key);
```

Two requests with the same `Idempotency-Key` produce one row by design. Two rows with different keys are two genuine requests.

## 8. Suspected balance discrepancy

Transfers move money between wallets and top-ups add money, so the totals must match:

```sql
SELECT
  (SELECT COALESCE(SUM(balance), 0) FROM wallets) AS total_balances,
  (SELECT COALESCE(SUM(amount), 0) FROM transactions
     WHERE type = 'TOPUP' AND status = 'SUCCESS') AS total_topups;

SELECT account_no, balance FROM wallets WHERE balance < 0;
```

If the two totals differ or a balance is negative, stop writes if possible, preserve the database state and logs, and investigate by replaying that wallet's SUCCESS transactions in order. Do not "fix" balances by hand without recording the reason.

## What to collect for any incident

- Correlation ids of failing requests and the time window.
- Application logs, RabbitMQ queue depths, Postgres activity (`pg_stat_activity`), Redis availability.
- Whether the reconciliation query in section 8 still holds.
