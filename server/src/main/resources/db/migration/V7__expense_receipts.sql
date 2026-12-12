-- The image lives in the receipt store (RECEIPTS_DIR), named after the expense id.
ALTER TABLE expenses ADD COLUMN receipt_type VARCHAR(16);
ALTER TABLE expenses ADD COLUMN receipt_uploaded_at TIMESTAMP WITH TIME ZONE;
