-- Eliminar suscripciones primero para liberar el FK
DELETE FROM billing.subscriptions;
DELETE FROM billing.plans;

INSERT INTO billing.plans (
    name, display_name, price_monthly, price_yearly,
    max_requests, max_members, max_api_keys, features, active
)
VALUES
    (
        'free',
        'Free',
        0, 0,
        10000, 1, 2,
        ARRAY[
            'max_vehicles:5',
        'online_booking:false',
        'public_portal:false',
        'custom_domain:false',
        'sandbox',
        'basic_analytics'
            ],
        true
    ),
    (
        'pro',
        'Pro',
        29, 290,
        500000, 5, 10,
        ARRAY[
            'max_vehicles:25',
        'online_booking:true',
        'public_portal:false',
        'custom_domain:false',
        'sandbox',
        'advanced_analytics',
        'webhooks'
            ],
        true
    ),
    (
        'enterprise',
        'Enterprise',
        99, 990,
        -1, -1, 50,
        ARRAY[
            'max_vehicles:unlimited',
        'online_booking:true',
        'public_portal:true',
        'custom_domain:true',
        'sandbox',
        'advanced_analytics',
        'webhooks',
        'sso',
        'sla'
            ],
        true
    );