CREATE TABLE customers (
                           id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                           tenant_id       UUID NOT NULL,
                           first_name      VARCHAR(100) NOT NULL,
                           last_name       VARCHAR(100) NOT NULL,
                           email           VARCHAR(255) NOT NULL,
                           phone           VARCHAR(20),
                           document_type   VARCHAR(20) NOT NULL DEFAULT 'CC',
                           document_number VARCHAR(50) NOT NULL,
                           license_number  VARCHAR(50),
                           license_expiry  DATE,
                           license_verified BOOLEAN NOT NULL DEFAULT FALSE,
                           address         TEXT,
                           notes           TEXT,
                           active          BOOLEAN NOT NULL DEFAULT TRUE,
                           created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                           updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                           UNIQUE (tenant_id, email),
                           UNIQUE (tenant_id, document_number)
);

CREATE INDEX idx_customers_tenant_id ON customers(tenant_id);
CREATE INDEX idx_customers_email     ON customers(email);