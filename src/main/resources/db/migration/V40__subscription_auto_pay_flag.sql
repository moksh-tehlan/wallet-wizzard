-- The daily scheduler used to record every due recurring payment automatically, which double-counts
-- once payments are also imported from bank SMS (and records variable bills at a guessed amount).
-- Auto-recording is now opt-in per recurring payment.
ALTER TABLE subscriptions ADD COLUMN auto_pay BOOLEAN NOT NULL DEFAULT FALSE;
