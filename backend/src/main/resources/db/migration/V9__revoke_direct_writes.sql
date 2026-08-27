-- Closes the three gaps DECISIONS.md flagged as deferred technical debt
-- ("must be closed before backend ships"): app_user could read/forge
-- credentials and refresh tokens (Gap 4), impersonate another sender or
-- silently edit messages by writing directly to rw_messages (Gap 5), and
-- had no way to add channel members without an unsafe direct INSERT grant
-- (Gap 6). Fix shape is the same for all three: a narrow SECURITY DEFINER
-- routine that does the one legitimate thing, plus revoking the direct
-- table grant that let a raw app_user connection bypass it.

-- ---------------------------------------------------------------------
-- Gap 5: message impersonation via direct INSERT/UPDATE on rw_messages
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION rw_fn_send_message(
    p_channel_id UUID,
    p_sender_id UUID,
    p_content TEXT
) RETURNS rw_messages
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_message rw_messages;
BEGIN
    IF p_sender_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % does not match authenticated user', p_sender_id
            USING ERRCODE = '42501';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM rw_channel_members
        WHERE channel_id = p_channel_id AND user_id = p_sender_id
    ) THEN
        RAISE EXCEPTION 'FORBIDDEN: user % is not a member of channel %', p_sender_id, p_channel_id
            USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_messages (channel_id, sender_id, content, status)
    VALUES (p_channel_id, p_sender_id, p_content, 'sent')
    RETURNING * INTO v_message;

    RETURN v_message;
END;
$$;

CREATE OR REPLACE FUNCTION rw_fn_edit_message(
    p_message_id UUID,
    p_actor_id UUID,
    p_new_content TEXT
) RETURNS rw_messages
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_message rw_messages;
BEGIN
    IF p_actor_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % does not match authenticated user', p_actor_id
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_message FROM rw_messages WHERE id = p_message_id AND deleted_at IS NULL FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'NOT_FOUND: message % not found or deleted', p_message_id USING ERRCODE = 'P0002';
    END IF;

    IF v_message.sender_id <> p_actor_id THEN
        RAISE EXCEPTION 'FORBIDDEN: user % cannot edit message %', p_actor_id, p_message_id USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_message_edit_history (message_id, previous_content)
    VALUES (p_message_id, v_message.content);

    UPDATE rw_messages
    SET content = p_new_content, updated_at = now()
    WHERE id = p_message_id
    RETURNING * INTO v_message;

    RETURN v_message;
END;
$$;

CREATE OR REPLACE FUNCTION rw_fn_delete_message(
    p_message_id UUID,
    p_actor_id UUID
) RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_sender_id UUID;
BEGIN
    IF p_actor_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % does not match authenticated user', p_actor_id
            USING ERRCODE = '42501';
    END IF;

    SELECT sender_id INTO v_sender_id FROM rw_messages WHERE id = p_message_id AND deleted_at IS NULL FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'NOT_FOUND: message % not found or already deleted', p_message_id USING ERRCODE = 'P0002';
    END IF;

    IF v_sender_id <> p_actor_id THEN
        RAISE EXCEPTION 'FORBIDDEN: user % cannot delete message %', p_actor_id, p_message_id USING ERRCODE = '42501';
    END IF;

    UPDATE rw_messages SET deleted_at = now() WHERE id = p_message_id;
END;
$$;

ALTER TABLE rw_messages FORCE ROW LEVEL SECURITY;
REVOKE INSERT, UPDATE ON rw_messages FROM app_user;

-- ---------------------------------------------------------------------
-- Gap 4: rw_users / rw_refresh_tokens account takeover
-- ---------------------------------------------------------------------

-- The only two legitimate cross-user reads: looking up a user by email
-- during login, and resolving/rotating a refresh token. Neither has an
-- app.current_user_id GUC yet -- that's exactly what these calls establish.
CREATE FUNCTION rw_fn_login_lookup(p_email TEXT)
RETURNS TABLE(id UUID, password_hash VARCHAR)
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT id, password_hash
    FROM rw_users
    WHERE lower(email) = lower(p_email)
      AND deleted_at IS NULL;
$$;

CREATE FUNCTION rw_fn_save_refresh_token(
    p_user_id UUID,
    p_token_hash VARCHAR,
    p_expires_at TIMESTAMPTZ,
    p_rotated_from_id UUID
) RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_id UUID;
BEGIN
    INSERT INTO rw_refresh_tokens (user_id, token_hash, expires_at, rotated_from_id)
    VALUES (p_user_id, p_token_hash, p_expires_at, p_rotated_from_id)
    RETURNING id INTO v_id;
    RETURN v_id;
END;
$$;

CREATE FUNCTION rw_fn_find_usable_refresh_token(p_token_hash VARCHAR, p_now TIMESTAMPTZ)
RETURNS TABLE(id UUID, user_id UUID)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
        SELECT t.id, t.user_id
        FROM rw_refresh_tokens t
        WHERE t.token_hash = p_token_hash
          AND t.revoked_at IS NULL
          AND t.expires_at > p_now
        FOR UPDATE;
END;
$$;

CREATE FUNCTION rw_fn_revoke_refresh_token(p_token_id UUID, p_revoked_at TIMESTAMPTZ)
RETURNS VOID
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    UPDATE rw_refresh_tokens SET revoked_at = p_revoked_at WHERE id = p_token_id;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_login_lookup(TEXT) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_save_refresh_token(UUID, VARCHAR, TIMESTAMPTZ, UUID) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_find_usable_refresh_token(VARCHAR, TIMESTAMPTZ) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_revoke_refresh_token(UUID, TIMESTAMPTZ) TO app_user;

REVOKE SELECT, INSERT, UPDATE ON rw_users, rw_refresh_tokens FROM app_user;

-- rw_sp_get_users / rw_sp_edit_delete_user relied on the direct grants just
-- revoked; they must run with elevated rights now. rw_sp_edit_delete_user is
-- reachable from an authenticated context, so it also gets the actor/GUC
-- cross-check (rw_fn_login_lookup and the refresh-token functions above
-- can't: they run before any actor context exists).
CREATE OR REPLACE PROCEDURE rw_sp_get_users(
    IN p_limit INT,
    IN p_cursor_created_at TIMESTAMPTZ,
    IN p_cursor_id UUID,
    INOUT p_result refcursor DEFAULT 'rw_sp_get_users_cursor'
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    OPEN p_result FOR
        SELECT id, email, full_name, position, created_at
        FROM rw_users
        WHERE deleted_at IS NULL
          AND (p_cursor_created_at IS NULL OR (created_at, id) < (p_cursor_created_at, p_cursor_id))
        ORDER BY created_at DESC, id DESC
        LIMIT p_limit;
END;
$$;

CREATE OR REPLACE PROCEDURE rw_sp_edit_delete_user(
    IN p_user_id UUID,
    IN p_actor_id UUID,
    IN p_new_full_name VARCHAR,
    IN p_new_position VARCHAR,
    IN p_delete BOOLEAN
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF p_actor_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % does not match authenticated user', p_actor_id
            USING ERRCODE = '42501';
    END IF;

    IF p_actor_id <> p_user_id THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % cannot modify user %', p_actor_id, p_user_id
            USING ERRCODE = '42501';
    END IF;

    IF p_delete THEN
        UPDATE rw_users SET deleted_at = now() WHERE id = p_user_id AND deleted_at IS NULL;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'NOT_FOUND: user % not found or already deleted', p_user_id
                USING ERRCODE = 'P0002';
        END IF;
    ELSE
        UPDATE rw_users
        SET full_name = COALESCE(p_new_full_name, full_name),
            position = COALESCE(p_new_position, position)
        WHERE id = p_user_id AND deleted_at IS NULL;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'NOT_FOUND: user % not found or deleted', p_user_id
                USING ERRCODE = 'P0002';
        END IF;
    END IF;
END;
$$;

-- ---------------------------------------------------------------------
-- Gap 6: channel membership management
-- ---------------------------------------------------------------------

CREATE FUNCTION rw_fn_add_channel_member(
    p_channel_id UUID,
    p_actor_id UUID,
    p_new_member_id UUID
) RETURNS rw_channel_members
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_member rw_channel_members;
BEGIN
    IF p_actor_id <> current_setting('app.current_user_id', true)::uuid THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % does not match authenticated user', p_actor_id
            USING ERRCODE = '42501';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM rw_channel_members
        WHERE channel_id = p_channel_id AND user_id = p_actor_id AND role = 'admin'
    ) THEN
        RAISE EXCEPTION 'FORBIDDEN: user % is not an admin of channel %', p_actor_id, p_channel_id
            USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_channel_members (channel_id, user_id, role)
    VALUES (p_channel_id, p_new_member_id, 'member')
    RETURNING * INTO v_member;

    RETURN v_member;
END;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_add_channel_member(UUID, UUID, UUID) TO app_user;
