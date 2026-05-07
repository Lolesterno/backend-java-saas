CREATE TABLE billing.usage_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    metric VARCHAR(50) NOT NULL,
    quantity BIGINT NOT NULL DEFAULT 1,
    period VARCHAR(7) NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_usage_records_tenant_period ON billing.usage_records(tenant_id, period);
CREATE INDEX idx_usage_records_metric ON billing.usage_records(metric);