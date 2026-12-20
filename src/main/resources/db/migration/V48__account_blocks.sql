-- Pausing an account (abuse, fraud, a compromised login): until blocked_until passes, every request and sign-in is
-- refused with the reason. NULL = not blocked. A far-future time = until lifted by hand.
ALTER TABLE users ADD COLUMN blocked_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN blocked_reason TEXT;

-- Admin actions run without a signed-in user, so RLS would hide the row: these look it up by email instead.
CREATE FUNCTION admin_set_block(p_email TEXT, p_until TIMESTAMPTZ, p_reason TEXT) RETURNS UUID
    LANGUAGE sql VOLATILE SECURITY DEFINER SET search_path = public AS
$$ UPDATE users SET blocked_until = p_until, blocked_reason = p_reason WHERE email = lower(p_email) RETURNING id $$;
GRANT EXECUTE ON FUNCTION admin_set_block(TEXT, TIMESTAMPTZ, TEXT) TO walletwizzard_app;

CREATE FUNCTION admin_user_status(p_email TEXT)
    RETURNS TABLE (id UUID, name TEXT, created_at TIMESTAMPTZ, blocked_until TIMESTAMPTZ, blocked_reason TEXT)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS
$$ SELECT id, name::TEXT, created_at, blocked_until, blocked_reason FROM users WHERE email = lower(p_email) $$;
GRANT EXECUTE ON FUNCTION admin_user_status(TEXT) TO walletwizzard_app;
