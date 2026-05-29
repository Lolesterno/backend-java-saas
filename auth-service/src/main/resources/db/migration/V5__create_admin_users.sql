CREATE TABLE public.admin_users (
                                    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                    email           VARCHAR(255) NOT NULL UNIQUE,
                                    password        VARCHAR(255) NOT NULL,
                                    name            VARCHAR(255) NOT NULL,
                                    role            VARCHAR(50)  NOT NULL DEFAULT 'ADMIN',
                                    active          BOOLEAN      NOT NULL DEFAULT TRUE,
                                    created_by      UUID,
                                    last_login_at   TIMESTAMPTZ,
                                    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
                                    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_admin_users_email ON public.admin_users(email);

-- Seed del primer super admin (password: Admin@Platform2024!)
INSERT INTO public.admin_users (email, password, name, role)
VALUES (
           'admin@platform.com',
           '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQyCkJ1GZMkp5H3G9mMCdAcHm',
           'Super Admin',
           'SUPER_ADMIN'
       );