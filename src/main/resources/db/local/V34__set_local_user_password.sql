-- LOCAL PROFILE ONLY (db/local is not on production's Flyway path).
-- Sets a bcrypt password hash on the local dev user so the REST API can be tested. The hash comes from
-- LOCAL_USER_PASSWORD_HASH (application-local.yaml); when it's unset this migration does nothing.
UPDATE users
SET    password_hash = '${local_user_password_hash}'
WHERE  id = '00000000-0000-7000-8000-000000000001'
  AND  '${local_user_password_hash}' <> '';
