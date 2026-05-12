CREATE TABLE vehicles (
                          id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                          tenant_id       UUID NOT NULL,
                          type            VARCHAR(20) NOT NULL,
                          brand           VARCHAR(100) NOT NULL,
                          model           VARCHAR(100) NOT NULL,
                          year            INTEGER NOT NULL,
                          plate           VARCHAR(20) NOT NULL UNIQUE,
                          color           VARCHAR(50),
                          vin             VARCHAR(50) UNIQUE,
                          seats           INTEGER,
                          transmission    VARCHAR(20) DEFAULT 'MANUAL',
                          fuel_type       VARCHAR(20) DEFAULT 'GASOLINE',
                          daily_rate      NUMERIC(12,2),
                          hourly_rate     NUMERIC(12,2),
                          weekly_rate     NUMERIC(12,2),
                          monthly_rate    NUMERIC(12,2),
                          status          VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
                          description     TEXT,
                          images          TEXT[],
                          features        TEXT[],
                          created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                          updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_vehicles_tenant_id ON vehicles(tenant_id);
CREATE INDEX idx_vehicles_status    ON vehicles(status);
CREATE INDEX idx_vehicles_type      ON vehicles(type);