-- ---------------------------------------------------------------------
-- Seed support: no function existed anywhere to create a user or a
-- channel (only login-lookup and add-member-to-an-existing-channel did).
-- Without these, the --seed loader documented in README.md has nothing
-- to call, and there is no way to provision a working login at all.
-- ---------------------------------------------------------------------

-- rw_users has zero direct grants for app_user since V9 (account-takeover
-- gap). Creating a user is a pre-authentication operation, like login
-- lookup and refresh-token issuance, so it needs the same SECURITY
-- DEFINER treatment and cannot have an actor/GUC cross-check (no actor
-- context exists yet).
CREATE FUNCTION rw_fn_create_user(
    p_email TEXT,
    p_password_hash TEXT,
    p_full_name TEXT,
    p_position TEXT
) RETURNS TABLE(id UUID)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
    INSERT INTO rw_users (email, password_hash, full_name, position)
    VALUES (p_email, p_password_hash, p_full_name, p_position)
    RETURNING rw_users.id;
END;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_create_user(TEXT, TEXT, TEXT, TEXT) TO app_user;

-- app_user still holds a raw INSERT grant on rw_channels from V4 (never
-- revoked), but it is dead in practice: rw_channels_by_membership has no
-- WITH CHECK, so Postgres reuses USING for the inserted row too, and a
-- brand-new channel can never already be in rw_channel_members -- every
-- direct INSERT is rejected by RLS regardless of the grant. Revoke the
-- grant explicitly so the privilege model states what is actually true,
-- matching the V9 cleanup for rw_users/rw_messages, and route channel
-- creation through a SECURITY DEFINER function that creates the channel
-- and seats its creator as admin atomically (there is no membership row
-- to check against until that happens).
REVOKE INSERT ON rw_channels FROM app_user;

CREATE FUNCTION rw_fn_create_channel(
    p_name TEXT,
    p_type TEXT,
    p_creator_id UUID
) RETURNS TABLE(id UUID, name VARCHAR, type VARCHAR)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_channel rw_channels;
BEGIN
    IF p_creator_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: creator % does not match authenticated user', p_creator_id
            USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_channels (name, type)
    VALUES (p_name, p_type)
    RETURNING * INTO v_channel;

    INSERT INTO rw_channel_members (channel_id, user_id, role)
    VALUES (v_channel.id, p_creator_id, 'admin');

    RETURN QUERY SELECT v_channel.id, v_channel.name, v_channel.type;
END;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_create_channel(TEXT, TEXT, UUID) TO app_user;
