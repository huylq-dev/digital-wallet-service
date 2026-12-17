-- Tables for the transactional outbox and the idempotent consumers (brief sections 5 and 6).

CREATE TABLE outbox_event (
    event_id       UUID PRIMARY KEY,
    transaction_id BIGINT      NOT NULL,
    payload        JSONB       NOT NULL,
    status         VARCHAR(10) NOT NULL DEFAULT 'NEW',
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ,
    CONSTRAINT fk_outbox_event_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    CONSTRAINT ck_outbox_event_status CHECK (status IN ('NEW', 'PUBLISHED')),
    CONSTRAINT ck_outbox_event_published_at CHECK ((status = 'PUBLISHED') = (published_at IS NOT NULL))
);

-- The relay only ever reads NEW rows, oldest first.
CREATE INDEX idx_outbox_event_new ON outbox_event (created_at) WHERE status = 'NEW';

-- The audit consumer relies on the primary key to ignore duplicate events.
CREATE TABLE audit_log (
    event_id       UUID PRIMARY KEY,
    transaction_no VARCHAR(40) NOT NULL,
    payload        JSONB       NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The notification consumer records (event_id, consumer) to ignore duplicate events.
CREATE TABLE processed_event (
    event_id     UUID        NOT NULL,
    consumer     VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, consumer)
);
