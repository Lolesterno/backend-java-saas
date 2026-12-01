-- La entidad Subscription declara requests_used desde el primer commit, pero ninguna migración
-- creaba la columna y billing-service no arrancaba (ddl-auto=validate).
ALTER TABLE billing.subscriptions
    ADD COLUMN IF NOT EXISTS requests_used INTEGER DEFAULT 0;
