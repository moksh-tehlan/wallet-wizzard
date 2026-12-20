-- Email verification and "sign out of all devices".
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN session_version INT NOT NULL DEFAULT 0;
-- Accounts made before verification existed are trusted as they are.
UPDATE users SET email_verified = TRUE;

-- One-time codes emailed to the user: verify the email address, or reset a forgotten password.
CREATE TABLE auth_codes (
    id         UUID        NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose    VARCHAR(20) NOT NULL,          -- VERIFY_EMAIL | RESET_PASSWORD
    code_hash  VARCHAR(100) NOT NULL,         -- BCrypt; the code itself is never stored
    expires_at TIMESTAMPTZ NOT NULL,
    attempts   INT         NOT NULL DEFAULT 0,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_auth_codes_user ON auth_codes (user_id, purpose);

ALTER TABLE auth_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE auth_codes FORCE  ROW LEVEL SECURITY;
CREATE POLICY pol_auth_codes ON auth_codes FOR ALL TO walletwizzard_app
    USING     (user_id::TEXT = current_setting('app.current_user_id', true))
    WITH CHECK (user_id::TEXT = current_setting('app.current_user_id', true));
