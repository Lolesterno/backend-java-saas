CREATE TABLE tenant_payment_config (
                                       id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                       tenant_id       UUID NOT NULL UNIQUE,
                                       gateway_type    VARCHAR(20) NOT NULL DEFAULT 'STRIPE',
                                       public_key      TEXT,
                                       secret_key      TEXT NOT NULL,
                                       webhook_secret  TEXT,
                                       mode            VARCHAR(10) NOT NULL DEFAULT 'sandbox',
                                       active          BOOLEAN NOT NULL DEFAULT TRUE,
                                       created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                       updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tenant_payment_config_tenant_id ON tenant_payment_config(tenant_id);