-- "groups" is reserved in some SQL dialects, hence the prefix.
CREATE TABLE split_groups (
    id             UUID PRIMARY KEY,
    name           VARCHAR(50) NOT NULL,
    type           VARCHAR(16) NOT NULL,
    currency       CHAR(3)     NOT NULL,
    simplify_debts BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by     UUID        NOT NULL REFERENCES users (id),
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    deleted_at     TIMESTAMP WITH TIME ZONE
);

-- Members are soft-removed so past expenses keep pointing at a real name.
-- user_id is NULL for placeholders: people added by name who don't have an account (yet).
CREATE TABLE split_group_members (
    id         UUID PRIMARY KEY,
    group_id   UUID        NOT NULL REFERENCES split_groups (id) ON DELETE CASCADE,
    user_id    UUID        REFERENCES users (id),
    name       VARCHAR(60) NOT NULL,
    email      VARCHAR(254),
    role       VARCHAR(16) NOT NULL,
    joined_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    removed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX split_group_members_group_idx ON split_group_members (group_id);
CREATE INDEX split_group_members_user_idx ON split_group_members (user_id);
