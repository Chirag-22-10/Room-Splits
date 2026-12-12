-- Shareable invite codes. One active code per group; expired or revoked codes stop working.
CREATE TABLE group_invites (
    code       VARCHAR(16) PRIMARY KEY,
    group_id   UUID NOT NULL REFERENCES split_groups (id) ON DELETE CASCADE,
    created_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX group_invites_group_idx ON group_invites (group_id);
