-- Password hash for native (email/password) auth used by the Android app.
-- Nullable: existing OAuth-only users (Cognito) will have NULL until they set a password.
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_hash VARCHAR(255);
