-- A refresh used to kill the previous access token at once, so other tabs of the same session and
-- requests already in flight got 401. The replaced token now stays valid until
-- previous_access_token_expires_at (a short grace, never past that token's own expiry).
ALTER TABLE user_sessions
    ADD COLUMN IF NOT EXISTS previous_access_token_hash varchar(255),
    ADD COLUMN IF NOT EXISTS previous_access_token_expires_at timestamptz;

CREATE INDEX IF NOT EXISTS idx_user_sessions_previous_access_token_hash
    ON user_sessions(previous_access_token_hash)
    WHERE previous_access_token_hash IS NOT NULL;

-- Same contract as V100, plus the just-rotated token while its grace lasts.
CREATE OR REPLACE FUNCTION public.erg_resolve_session_tenant(p_access_token_hash varchar)
RETURNS varchar
LANGUAGE sql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT CASE
        WHEN count(DISTINCT session.tenant_id) = 1 THEN max(session.tenant_id)
        ELSE NULL
    END
    FROM public.user_sessions session
    WHERE session.tenant_id IS NOT NULL
      AND session.tenant_id <> ''
      AND session.revoked_at IS NULL
      AND session.expires_at > CURRENT_TIMESTAMP
      AND ((session.access_token_hash = p_access_token_hash
              AND (session.access_token_expires_at IS NULL OR session.access_token_expires_at > CURRENT_TIMESTAMP))
          OR (session.previous_access_token_hash = p_access_token_hash
              AND session.previous_access_token_expires_at > CURRENT_TIMESTAMP))
$$;
