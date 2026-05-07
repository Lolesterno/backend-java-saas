CREATE TABLE payment.encryption_keys (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL UNIQUE,
    key_value   TEXT NOT NULL,
    iv_value    TEXT NOT NULL,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    rotated_at  TIMESTAMPTZ
);

CREATE INDEX idx_encryption_keys_tenant_id ON payment.encryption_keys(tenant_id);