-- Users and wallets (brief section 6). Money is NUMERIC(19,2); a balance can never go negative.

CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username      VARCHAR(32)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(10)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT ck_users_username_lower CHECK (username = lower(username)),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'USER'))
);

CREATE TABLE wallets (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_no  VARCHAR(10)   NOT NULL,
    user_id     BIGINT        NOT NULL,
    balance     NUMERIC(19, 2) NOT NULL DEFAULT 0,
    daily_limit NUMERIC(19, 2) NOT NULL,
    status      VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE',
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_wallets_account_no UNIQUE (account_no),
    CONSTRAINT uq_wallets_user_id UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_wallets_account_no CHECK (account_no ~ '^[0-9]{10}$'),
    CONSTRAINT ck_wallets_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT ck_wallets_daily_limit_non_negative CHECK (daily_limit >= 0),
    CONSTRAINT ck_wallets_status CHECK (status IN ('ACTIVE', 'LOCKED'))
);
