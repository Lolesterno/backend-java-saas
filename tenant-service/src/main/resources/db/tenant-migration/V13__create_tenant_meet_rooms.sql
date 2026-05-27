CREATE TABLE meet_rooms (
                            id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                            tenant_id       UUID NOT NULL,
                            name            VARCHAR(255) NOT NULL,
                            host_id         UUID NOT NULL,
                            host_name       VARCHAR(255),
                            status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                            started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                            ended_at        TIMESTAMPTZ,
                            participant_count INTEGER NOT NULL DEFAULT 0,
                            created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_meet_rooms_tenant_id ON meet_rooms(tenant_id);
CREATE INDEX idx_meet_rooms_status    ON meet_rooms(status);