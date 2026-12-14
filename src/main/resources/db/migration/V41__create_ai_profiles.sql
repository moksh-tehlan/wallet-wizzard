-- What the user tells the AI assistant about themselves ("pan shops are cigarettes", "I pay my parents in cash"),
-- used when it categorises SMS, answers questions and writes insights.
CREATE TABLE ai_profiles (
    user_id    UUID        NOT NULL PRIMARY KEY REFERENCES users(id),
    about      TEXT        NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE ai_profiles ENABLE ROW LEVEL SECURITY;
CREATE POLICY ai_profiles_user ON ai_profiles
    USING (user_id = (current_setting('app.current_user_id'))::uuid);
