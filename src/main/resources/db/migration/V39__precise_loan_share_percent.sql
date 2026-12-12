-- A fixed monthly contribution (e.g. ₹28,200 of a ₹33,409 EMI = 84.408393%) needs more than 2 decimals,
-- or the share drifts by paise every month.
ALTER TABLE loan_participants ALTER COLUMN share_percent TYPE NUMERIC(9, 6);
