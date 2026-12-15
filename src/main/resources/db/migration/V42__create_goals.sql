-- Savings goals (a bike, a trip, an emergency fund…): a target, an optional date, and how much is put aside so far.
-- Money set aside is tracked here as progress; it stays in the user's accounts.
CREATE TABLE goals (
    id          UUID           NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    user_id     UUID           NOT NULL REFERENCES users(id),
    name        VARCHAR(80)    NOT NULL,
    icon        VARCHAR(30)    NOT NULL DEFAULT 'savings',
    target      NUMERIC(18, 2) NOT NULL CHECK (target > 0),
    saved       NUMERIC(18, 2) NOT NULL DEFAULT 0 CHECK (saved >= 0),
    target_date DATE,
    status      VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX idx_goals_user ON goals (user_id);

ALTER TABLE goals ENABLE ROW LEVEL SECURITY;
CREATE POLICY goals_user ON goals
    USING (user_id = (current_setting('app.current_user_id'))::uuid);
