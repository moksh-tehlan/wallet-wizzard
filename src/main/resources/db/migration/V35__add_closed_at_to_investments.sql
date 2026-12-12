-- Closing an investment used to leave it "open": it stayed in the portfolio at full value and
-- could be closed (and paid out) again. closed_at marks it redeemed.
ALTER TABLE investments ADD COLUMN closed_at DATE;
