-- PAY-101: Account storage.
--
-- Money is stored as BIGINT in MINOR units (paise for INR, cents for USD).
-- Never FLOAT/DOUBLE: 0.1 + 0.2 != 0.3 in binary floating point, and in a
-- ledger that error compounds into real money going missing.

CREATE TABLE accounts (
    id                UUID         PRIMARY KEY,
    account_number    VARCHAR(20)  NOT NULL UNIQUE,
    owner_name        VARCHAR(140) NOT NULL,
    currency          VARCHAR(3)   NOT NULL,
    balance_minor     BIGINT       NOT NULL DEFAULT 0,
    status            VARCHAR(16)  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- Defence in depth. Even if a future code change has a bug, the database
    -- itself refuses to let an account go overdrawn.
    CONSTRAINT chk_accounts_balance_non_negative CHECK (balance_minor >= 0),
    CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    CONSTRAINT chk_accounts_currency_iso CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX idx_accounts_status ON accounts (status);
