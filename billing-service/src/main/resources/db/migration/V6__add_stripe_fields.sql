ALTER TABLE billing.subscriptions
    ADD COLUMN IF NOT EXISTS stripe_customer_id  VARCHAR(255),
    ADD COLUMN IF NOT EXISTS stripe_payment_intent_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_subscriptions_stripe_customer
    ON billing.subscriptions(stripe_customer_id);