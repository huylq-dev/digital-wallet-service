-- Transactions (brief section 6). Account numbers are plain columns, not foreign keys: the brief lists
-- none, and a foreign key would add row locks on hot wallets.
-- UNIQUE (initiated_by, idempotency_key) is the real idempotency guard (brief section 5).

CREATE TABLE transactions (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_no  VARCHAR(40)    NOT NULL,
    initiated_by    BIGINT         NOT NULL,
    idempotency_key VARCHAR(64)    NOT NULL,
    payload_hash    VARCHAR(64)    NOT NULL,
    type            VARCHAR(10)    NOT NULL,
    sender_acc_no   VARCHAR(10),
    receiver_acc_no VARCHAR(10)    NOT NULL,
    amount          NUMERIC(19, 2) NOT NULL,
    status          VARCHAR(10)    NOT NULL,
    failure_reason  VARCHAR(30),
    remarks         VARCHAR(255),
    submitted_at    TIMESTAMPTZ    NOT NULL,
    executed_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uq_transactions_transaction_no UNIQUE (transaction_no),
    CONSTRAINT uq_transactions_idempotency UNIQUE (initiated_by, idempotency_key),
    CONSTRAINT fk_transactions_initiated_by FOREIGN KEY (initiated_by) REFERENCES users (id),
    CONSTRAINT ck_transactions_type CHECK (type IN ('TOPUP', 'TRANSFER')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('SUCCESS', 'FAILED')),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    -- A top-up has no sender; a transfer always has one.
    CONSTRAINT ck_transactions_sender_by_type CHECK (
        (type = 'TRANSFER' AND sender_acc_no IS NOT NULL) OR (type = 'TOPUP' AND sender_acc_no IS NULL)),
    -- A reason is stored exactly when the transaction failed.
    CONSTRAINT ck_transactions_failure_reason CHECK ((status = 'FAILED') = (failure_reason IS NOT NULL))
);

-- Daily-limit sum: SUCCESS transfers of one sender since the start of the day.
CREATE INDEX idx_transactions_sender_status_executed
    ON transactions (sender_acc_no, status, executed_at);
-- History of the money a wallet received.
CREATE INDEX idx_transactions_receiver_executed
    ON transactions (receiver_acc_no, executed_at);
