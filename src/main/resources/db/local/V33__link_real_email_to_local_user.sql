-- LOCAL PROFILE ONLY (db/local is not on production's Flyway path).
-- Links your real login email to the local dev user, which holds the local data. The email comes from
-- LOCAL_USER_EMAIL (application-local.yaml); when it's unset this migration does nothing.
-- Must DELETE the duplicate row BEFORE the UPDATE to avoid a transient unique-constraint violation.
DO $$
DECLARE
    v_email TEXT := '${local_user_email}';
    v_hash  TEXT;
BEGIN
    IF v_email = '' THEN
        RETURN;
    END IF;

    -- Grab the password_hash from the registration-created user (if it exists)
    SELECT password_hash INTO v_hash
    FROM   users
    WHERE  email = v_email
      AND  id   != '00000000-0000-7000-8000-000000000001'
    LIMIT  1;

    -- Remove the duplicate user first
    DELETE FROM users
    WHERE  email = v_email
      AND  id   != '00000000-0000-7000-8000-000000000001';

    -- Now safely assign the email (and password_hash if we found one) to the local dev user
    UPDATE users
    SET    email         = v_email,
           password_hash = COALESCE(v_hash, password_hash)
    WHERE  id = '00000000-0000-7000-8000-000000000001';
END $$;
