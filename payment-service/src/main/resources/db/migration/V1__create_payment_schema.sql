CREATE SCHEMA IF NOT EXISTS payment;

CREATE TABLE payment.cards_vault (
     id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
     token           VARCHAR(255) NOT NULL UNIQUE,
     tenant_id       UUID NOT NULL,
     card_hash       VARCHAR(255) NOT NULL,
     encrypted_pan   TEXT NOT NULL,
     last_four       VARCHAR(4) NOT NULL,
     brand           VARCHAR(20) NOT NULL,
     expiry_month    VARCHAR(2) NOT NULL,
     expiry_year     VARCHAR(4) NOT NULL,
     card_holder     VARCHAR(255),
     active          BOOLEAN NOT NULL DEFAULT TRUE,
     created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_cards_vault_token     ON payment.cards_vault(token);
CREATE INDEX idx_cards_vault_card_hash ON payment.cards_vault(card_hash);
CREATE INDEX idx_cards_vault_tenant_id ON payment.cards_vault(tenant_id);