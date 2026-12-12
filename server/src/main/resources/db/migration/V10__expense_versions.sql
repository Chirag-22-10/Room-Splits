-- Bumped on every change (edit, delete, restore, receipt), so clients can tell which copy is newer.
ALTER TABLE expenses ADD COLUMN version INTEGER NOT NULL DEFAULT 1;
CREATE INDEX expenses_group_updated_idx ON expenses (group_id, updated_at);
