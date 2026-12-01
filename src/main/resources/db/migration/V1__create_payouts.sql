CREATE TABLE payouts
(
    id                 UUID PRIMARY KEY,
    idempotency_key    VARCHAR(255)   NOT NULL,
    request_hash       VARCHAR(64)    NOT NULL,
    account_id         VARCHAR(64)    NOT NULL,
    amount             NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency           VARCHAR(3)     NOT NULL,
    status             VARCHAR(16)    NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'SETTLED', 'FAILED')),
    provider_reference VARCHAR(64),
    attempts           INT            NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ    NOT NULL,
    updated_at         TIMESTAMPTZ    NOT NULL,

    -- The invariant the whole service rests on: one idempotency key, one payout.
    CONSTRAINT uq_payouts_idempotency_key UNIQUE (idempotency_key),
    -- A settled payout always carries the provider's reference.
    CONSTRAINT ck_payouts_settled_has_reference CHECK (status <> 'SETTLED' OR provider_reference IS NOT NULL)
);

-- Serves the scheduler's "oldest pending first" scan and the stuck-PROCESSING reclaim.
CREATE INDEX ix_payouts_status_updated_at ON payouts (status, updated_at);
