CREATE TABLE meet_chat_messages (
                                    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                    room_id     UUID NOT NULL REFERENCES meet_rooms(id) ON DELETE CASCADE,
                                    tenant_id   UUID NOT NULL,
                                    sender_id   UUID,
                                    sender_name VARCHAR(255) NOT NULL,
                                    message     TEXT NOT NULL,
                                    sent_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_meet_chat_room_id   ON meet_chat_messages(room_id);
CREATE INDEX idx_meet_chat_tenant_id ON meet_chat_messages(tenant_id);