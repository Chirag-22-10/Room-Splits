-- Amounts are BIGINT minor units (paise, cents): never floating point.
-- Expenses are soft-deleted so a delete can be undone and other devices learn about it when syncing.
CREATE TABLE expenses (
    id          UUID PRIMARY KEY,
    group_id    UUID         NOT NULL REFERENCES split_groups (id) ON DELETE CASCADE,
    description VARCHAR(100) NOT NULL,
    amount      BIGINT       NOT NULL CHECK (amount > 0),
    currency    CHAR(3)      NOT NULL,
    spent_on    DATE         NOT NULL,
    split_mode  VARCHAR(16)  NOT NULL,
    notes       VARCHAR(500),
    created_by  UUID         NOT NULL REFERENCES users (id),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    deleted_at  TIMESTAMP WITH TIME ZONE
);

CREATE INDEX expenses_group_idx ON expenses (group_id, spent_on DESC);

-- Who paid. An expense can have several payers; their amounts sum to expenses.amount.
CREATE TABLE expense_payers (
    expense_id UUID   NOT NULL REFERENCES expenses (id) ON DELETE CASCADE,
    member_id  UUID   NOT NULL REFERENCES split_group_members (id),
    amount     BIGINT NOT NULL CHECK (amount >= 0),
    PRIMARY KEY (expense_id, member_id)
);

-- Who owes what. "value" is the input for the split mode (amount, basis points or shares);
-- "amount" is the computed share. Amounts sum to expenses.amount.
CREATE TABLE expense_splits (
    expense_id UUID    NOT NULL REFERENCES expenses (id) ON DELETE CASCADE,
    member_id  UUID    NOT NULL REFERENCES split_group_members (id),
    position   INTEGER NOT NULL,
    split_value BIGINT NOT NULL,
    amount     BIGINT  NOT NULL CHECK (amount >= 0),
    PRIMARY KEY (expense_id, member_id)
);
