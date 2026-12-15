-- Transaction lists and search page newest-first by (date, created_at, id), keyset-style: this index serves that
-- order directly. It covers everything the old (user_id, date) index did.
CREATE INDEX idx_je_user_date_created ON journal_entries (user_id, date DESC, created_at DESC, id DESC);
DROP INDEX IF EXISTS idx_je_user_date;
