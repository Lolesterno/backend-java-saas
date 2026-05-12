CREATE TABLE bookings (
                          id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                          tenant_id       UUID NOT NULL,
                          vehicle_id      UUID NOT NULL REFERENCES vehicles(id),
                          customer_id     UUID NOT NULL REFERENCES customers(id),
                          status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                          start_date      TIMESTAMPTZ NOT NULL,
                          end_date        TIMESTAMPTZ NOT NULL,
                          pickup_location TEXT,
                          return_location TEXT,
                          rate_type       VARCHAR(20) NOT NULL,
                          rate_amount     NUMERIC(12,2) NOT NULL,
                          total_amount    NUMERIC(12,2) NOT NULL,
                          currency        VARCHAR(3) NOT NULL DEFAULT 'COP',
                          deposit_amount  NUMERIC(12,2) DEFAULT 0,
                          notes           TEXT,
                          internal_notes  TEXT,
                          created_by      UUID,
                          source          VARCHAR(20) NOT NULL DEFAULT 'DASHBOARD',
                          payment_status  VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                          transaction_id  UUID,
                          created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                          updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_bookings_tenant_id   ON bookings(tenant_id);
CREATE INDEX idx_bookings_vehicle_id  ON bookings(vehicle_id);
CREATE INDEX idx_bookings_customer_id ON bookings(customer_id);
CREATE INDEX idx_bookings_status      ON bookings(status);
CREATE INDEX idx_bookings_dates       ON bookings(start_date, end_date);