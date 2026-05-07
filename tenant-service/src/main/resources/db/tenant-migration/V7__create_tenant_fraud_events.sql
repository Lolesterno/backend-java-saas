CREATE TABLE fraud_events (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id UUID NOT NULL,
    tenant_id      UUID NOT NULL,
    rule_name      VARCHAR(100) NOT NULL,
    score          INTEGER NOT NULL DEFAULT 0,
    action_taken   VARCHAR(20) NOT NULL,
    details        JSONB,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_fraud_events_transaction_id ON fraud_events(transaction_id);
CREATE INDEX idx_fraud_events_tenant_id      ON fraud_events(tenant_id);