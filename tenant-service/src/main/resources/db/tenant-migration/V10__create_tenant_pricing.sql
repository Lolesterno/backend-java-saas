CREATE TABLE pricing_seasons (
                                 id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                 tenant_id   UUID NOT NULL,
                                 name        VARCHAR(100) NOT NULL,
                                 start_date  DATE NOT NULL,
                                 end_date    DATE NOT NULL,
                                 multiplier  NUMERIC(4,2) NOT NULL DEFAULT 1.0,
                                 active      BOOLEAN NOT NULL DEFAULT TRUE,
                                 created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE vehicle_pricing (
                                 id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                 vehicle_id  UUID NOT NULL REFERENCES vehicles(id) ON DELETE CASCADE,
                                 tenant_id   UUID NOT NULL,
                                 rate_type   VARCHAR(20) NOT NULL,
                                 amount      NUMERIC(12,2) NOT NULL,
                                 currency    VARCHAR(3) NOT NULL DEFAULT 'COP',
                                 active      BOOLEAN NOT NULL DEFAULT TRUE,
                                 created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_vehicle_pricing_vehicle_id ON vehicle_pricing(vehicle_id);
CREATE INDEX idx_pricing_seasons_tenant_id  ON pricing_seasons(tenant_id);