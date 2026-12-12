-- Payments between members. Soft-deleted so a delete can be undone and synced.
CREATE TABLE settlements (
    id          UUID PRIMARY KEY,
    group_id    UUID        NOT NULL REFERENCES split_groups (id) ON DELETE CASCADE,
    from_member UUID        NOT NULL REFERENCES split_group_members (id),
    to_member   UUID        NOT NULL REFERENCES split_group_members (id),
    amount      BIGINT      NOT NULL CHECK (amount > 0),
    currency    CHAR(3)     NOT NULL,
    paid_on     DATE        NOT NULL,
    note        VARCHAR(200),
    method      VARCHAR(30),
    created_by  UUID        NOT NULL REFERENCES users (id),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    deleted_at  TIMESTAMP WITH TIME ZONE,
    CHECK (from_member <> to_member)
);

CREATE INDEX settlements_group_idx ON settlements (group_id, paid_on DESC);
