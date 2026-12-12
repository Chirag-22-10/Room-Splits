-- Stored by enum name; unknown values read back as GENERAL.
ALTER TABLE expenses ADD COLUMN category VARCHAR(24) NOT NULL DEFAULT 'GENERAL';
