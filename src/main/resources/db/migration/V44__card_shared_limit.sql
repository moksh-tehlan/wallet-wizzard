-- Two cards on one credit limit (e.g. HDFC Millennia and its UPI RuPay add-on): the card that shares points at the
-- card that holds the limit. Available credit and utilisation are then worked out for both together.
ALTER TABLE accounts ADD COLUMN limit_shared_with UUID REFERENCES accounts(id);
