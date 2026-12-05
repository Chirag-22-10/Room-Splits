-- The activity feed, written in the same transaction as the change it describes.
CREATE TABLE activity (
    id         UUID PRIMARY KEY,
    group_id   UUID        NOT NULL REFERENCES split_groups (id) ON DELETE CASCADE,
    actor_id   UUID        NOT NULL REFERENCES users (id),
    type       VARCHAR(32) NOT NULL,
    entity_id  UUID,
    details    TEXT        NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX activity_group_time_idx ON activity (group_id, created_at DESC, id DESC);
