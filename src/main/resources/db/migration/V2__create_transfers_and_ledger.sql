-- PAY-102 / PAY-103: Transfers and the double-entry ledger.

CREATE TABLE transfers (
    id                     UUID         PRIMARY KEY,

    -- The client sends Idempotency-Key. The UNIQUE constraint is what actually
    -- makes a retried payment safe: a duplicate insert fails at the database,
    -- not at a race-prone "check then act" in application code.
    idempotency_key        VARCHAR(64)  NOT NULL UNIQUE,

    source_account_id      UUID         NOT NULL REFERENCES accounts (id),
    destination_account_id UUID         NOT NULL REFERENCES accounts (id),
    amount_minor           BIGINT       NOT NULL,
    currency               VARCHAR(3)   NOT NULL,
    status                 VARCHAR(16)  NOT NULL,
    failure_reason         VARCHAR(255),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at           TIMESTAMPTZ,

    CONSTRAINT chk_transfers_amount_positive CHECK (amount_minor > 0),
    CONSTRAINT chk_transfers_distinct_accounts CHECK (source_account_id <> destination_account_id),
    CONSTRAINT chk_transfers_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_transfers_source ON transfers (source_account_id, created_at DESC);
CREATE INDEX idx_transfers_status ON transfers (status);

-- Double-entry ledger: every completed transfer writes exactly two rows,
-- one DEBIT and one CREDIT, of equal magnitude. Sum across the whole table
-- must always be zero. This is how real banks prove they have not lost money,
-- and it is the audit trail an RBI / regulator inspection would ask for.
CREATE TABLE ledger_entries (
    id                  UUID        PRIMARY KEY,
    transfer_id         UUID        NOT NULL REFERENCES transfers (id),
    account_id          UUID        NOT NULL REFERENCES accounts (id),
    direction           VARCHAR(6)  NOT NULL,
    amount_minor        BIGINT      NOT NULL,
    currency            VARCHAR(3)  NOT NULL,

    -- Balance snapshot after this entry was applied, so a statement can be
    -- rebuilt without replaying the entire table.
    balance_after_minor BIGINT      NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_ledger_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_amount_positive CHECK (amount_minor > 0)
);

CREATE INDEX idx_ledger_account ON ledger_entries (account_id, created_at DESC);
CREATE INDEX idx_ledger_transfer ON ledger_entries (transfer_id);
