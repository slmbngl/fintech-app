-- Account numbers come from a sequence: collision free even under concurrent account creation.
CREATE SEQUENCE account_number_seq START WITH 1000000001 INCREMENT BY 1;

CREATE TABLE customers (
    id          BIGSERIAL     PRIMARY KEY,
    first_name  VARCHAR(100)  NOT NULL,
    last_name   VARCHAR(100)  NOT NULL,
    email       VARCHAR(255)  NOT NULL,
    phone       VARCHAR(30),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_customers_email_lower ON customers (LOWER(email));

CREATE TABLE accounts (
    id              BIGSERIAL      PRIMARY KEY,
    account_number  VARCHAR(20)    NOT NULL,
    customer_id     BIGINT         NOT NULL REFERENCES customers (id),
    balance         NUMERIC(19, 2) NOT NULL DEFAULT 0,
    status          VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT         NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT uq_accounts_account_number UNIQUE (account_number),
    CONSTRAINT ck_accounts_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_accounts_customer_id ON accounts (customer_id);

CREATE TABLE transactions (
    id                   BIGSERIAL      PRIMARY KEY,
    reference            VARCHAR(40)    NOT NULL,
    type                 VARCHAR(20)    NOT NULL,
    status               VARCHAR(20)    NOT NULL,
    amount               NUMERIC(19, 2) NOT NULL,
    source_account_id    BIGINT         REFERENCES accounts (id),
    target_account_id    BIGINT         REFERENCES accounts (id),
    source_balance_after NUMERIC(19, 2),
    target_balance_after NUMERIC(19, 2),
    idempotency_key      VARCHAR(100),
    reversal_of_id       BIGINT         REFERENCES transactions (id),
    description          VARCHAR(255),
    failure_code         VARCHAR(50),
    failure_reason       VARCHAR(500),
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    completed_at         TIMESTAMPTZ,
    CONSTRAINT uq_transactions_reference UNIQUE (reference),
    CONSTRAINT uq_transactions_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transactions_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REVERSAL')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),
    CONSTRAINT ck_transactions_accounts CHECK (
        (source_account_id IS NOT NULL OR target_account_id IS NOT NULL)
        AND (source_account_id IS NULL OR target_account_id IS NULL OR source_account_id <> target_account_id)
    ),
    CONSTRAINT ck_transactions_type_accounts CHECK (
        (type = 'DEPOSIT'    AND source_account_id IS NULL     AND target_account_id IS NOT NULL) OR
        (type = 'WITHDRAWAL' AND source_account_id IS NOT NULL AND target_account_id IS NULL) OR
        (type = 'TRANSFER'   AND source_account_id IS NOT NULL AND target_account_id IS NOT NULL) OR
        (type = 'REVERSAL')
    ),
    CONSTRAINT ck_transactions_reversal CHECK ((type = 'REVERSAL') = (reversal_of_id IS NOT NULL)),
    CONSTRAINT ck_transactions_failed_has_code CHECK (status <> 'FAILED' OR failure_code IS NOT NULL)
);
CREATE INDEX idx_transactions_source_created ON transactions (source_account_id, created_at DESC);
CREATE INDEX idx_transactions_target_created ON transactions (target_account_id, created_at DESC);
CREATE INDEX idx_transactions_created_at     ON transactions (created_at);
-- A transaction can be reversed at most once. FAILED reversal attempts do not count,
-- so a reversal that failed (e.g. insufficient funds) can be retried later.
CREATE UNIQUE INDEX uq_transactions_reversal_of ON transactions (reversal_of_id)
    WHERE reversal_of_id IS NOT NULL AND status <> 'FAILED';

-- Financial records are append-only: never deleted, and immutable once they leave PENDING.
CREATE FUNCTION transactions_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Financial transaction records cannot be deleted (id=%)', OLD.id;
    END IF;
    IF OLD.status <> 'PENDING' THEN
        RAISE EXCEPTION 'Transaction % is final (%) and cannot be modified', OLD.id, OLD.status;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_transactions_guard
    BEFORE UPDATE OR DELETE ON transactions
    FOR EACH ROW EXECUTE FUNCTION transactions_guard();
