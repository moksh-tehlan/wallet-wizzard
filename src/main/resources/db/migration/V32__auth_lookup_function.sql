-- Auth lookup: finds a user's UUID by email, bypassing RLS.
-- SECURITY DEFINER runs with the schema owner's privileges.
-- Returns only the UUID — no sensitive columns exposed.
CREATE OR REPLACE FUNCTION find_user_id_by_email(p_email TEXT)
    RETURNS UUID
    LANGUAGE SQL
    SECURITY DEFINER
    SET search_path = public
AS $$
    SELECT id FROM users WHERE email = lower(p_email) LIMIT 1;
$$;

GRANT EXECUTE ON FUNCTION find_user_id_by_email(TEXT) TO walletwizzard_app;
