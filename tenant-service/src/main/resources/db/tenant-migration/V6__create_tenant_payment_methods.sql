CREATE TABLE payment_methods (
     id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
     tenant_id      UUID NOT NULL,
     token          VARCHAR(255) NOT NULL UNIQUE,
     card_last_four VARCHAR(4) NOT NULL,
     card_brand     VARCHAR(20) NOT NULL,
     expiry_month   VARCHAR(2) NOT NULL,
     expiry_year    VARCHAR(4) NOT NULL,
     card_holder    VARCHAR(255),
     active         BOOLEAN NOT NULL DEFAULT TRUE,
     created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_payment_methods_tenant_id ON payment_methods(tenant_id);
CREATE INDEX idx_payment_methods_token     ON payment_methods(token);