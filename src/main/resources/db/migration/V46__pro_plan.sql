-- WalletWizzard Pro: a 7-day trial for new accounts, then Free unless a Google Play subscription is active.
ALTER TABLE users ADD COLUMN trial_ends_at TIMESTAMPTZ;
-- Paid (or granted) Pro access runs until this time.
ALTER TABLE users ADD COLUMN pro_until TIMESTAMPTZ;
-- Everyone who signed up before plans existed keeps Pro for good.
UPDATE users SET pro_until = '2099-12-31T00:00:00Z';

-- Google Play subscriptions, as last verified with Google.
CREATE TABLE play_purchases (
    id             UUID         NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purchase_token TEXT         NOT NULL UNIQUE,
    product_id     VARCHAR(100) NOT NULL,
    state          VARCHAR(60)  NOT NULL,
    expires_at     TIMESTAMPTZ,
    auto_renewing  BOOLEAN      NOT NULL DEFAULT FALSE,
    checked_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_play_purchases_user ON play_purchases (user_id);

-- Free-plan allowances used per month (e.g. assistant questions).
CREATE TABLE plan_usage (
    user_id   UUID       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    period    VARCHAR(7) NOT NULL,           -- yyyy-MM
    assistant INT        NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, period)
);

ALTER TABLE play_purchases ENABLE ROW LEVEL SECURITY;
ALTER TABLE play_purchases FORCE  ROW LEVEL SECURITY;
CREATE POLICY pol_play_purchases ON play_purchases FOR ALL TO walletwizzard_app
    USING     (user_id::TEXT = current_setting('app.current_user_id', true))
    WITH CHECK (user_id::TEXT = current_setting('app.current_user_id', true));

ALTER TABLE plan_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE plan_usage FORCE  ROW LEVEL SECURITY;
CREATE POLICY pol_plan_usage ON plan_usage FOR ALL TO walletwizzard_app
    USING     (user_id::TEXT = current_setting('app.current_user_id', true))
    WITH CHECK (user_id::TEXT = current_setting('app.current_user_id', true));

-- A purchase token must never unlock two accounts: look it up across users (RLS would hide the other one).
CREATE FUNCTION play_purchase_owner(token TEXT) RETURNS UUID
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS
$$ SELECT user_id FROM play_purchases WHERE purchase_token = token $$;
GRANT EXECUTE ON FUNCTION play_purchase_owner(TEXT) TO walletwizzard_app;
