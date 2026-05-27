CREATE TABLE transactions (
                              id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                              tenant_id         UUID NOT NULL,
                              amount            NUMERIC(12,2) NOT NULL,
                              currency          VARCHAR(3) NOT NULL DEFAULT 'COP',
                              status            VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                              card_token        VARCHAR(255),
                              card_last_four    VARCHAR(4),
                              card_brand        VARCHAR(20),
                              response_code     VARCHAR(255),
                              response_message  VARCHAR(500),
                              idempotency_key   VARCHAR(255) UNIQUE,
                              description       VARCHAR(500),
                              metadata          JSONB,
                              created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                              updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);