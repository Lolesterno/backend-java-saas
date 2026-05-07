INSERT INTO billing.plans (name, display_name, price_monthly, price_yearly, max_requests, max_members, max_api_keys, features)
VALUES
    ('free',       'Free',       0,     0,      10000,   1,  2,  ARRAY['sandbox', 'basic_analytics']),
    ('pro',        'Pro',        29,    290,    500000,  5,  10, ARRAY['sandbox', 'advanced_analytics', 'webhooks', 'custom_domain']),
    ('enterprise', 'Enterprise', 199,   1990,   -1,      50, 50, ARRAY['sandbox', 'advanced_analytics', 'webhooks', 'custom_domain', 'sso', 'sla']);