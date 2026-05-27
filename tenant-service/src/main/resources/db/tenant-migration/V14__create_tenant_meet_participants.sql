CREATE TABLE meet_participants (
                                   id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                   room_id     UUID NOT NULL REFERENCES meet_rooms(id) ON DELETE CASCADE,
                                   tenant_id   UUID NOT NULL,
                                   user_id     UUID,
                                   name        VARCHAR(255) NOT NULL,
                                   role        VARCHAR(20) NOT NULL DEFAULT 'PARTICIPANT',
                                   joined_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                   left_at     TIMESTAMPTZ,
                                   duration_seconds INTEGER
);

CREATE INDEX idx_meet_participants_room_id   ON meet_participants(room_id);
CREATE INDEX idx_meet_participants_tenant_id ON meet_participants(tenant_id);