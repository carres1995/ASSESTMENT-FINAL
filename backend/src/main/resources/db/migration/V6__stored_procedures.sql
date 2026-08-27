CREATE OR REPLACE PROCEDURE rw_sp_get_users(
    IN p_limit INT,
    IN p_cursor_created_at TIMESTAMPTZ,
    IN p_cursor_id UUID,
    INOUT p_result refcursor DEFAULT 'rw_sp_get_users_cursor'
)
LANGUAGE plpgsql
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
AS $$
BEGIN
    -- MVP scope: self-service only. Admin-on-behalf-of editing is out of
    -- scope for the assessment window; see DECISIONS.md MVP cuts if added later.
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

GRANT EXECUTE ON PROCEDURE rw_sp_get_users(INT, TIMESTAMPTZ, UUID, refcursor) TO app_user;
GRANT EXECUTE ON PROCEDURE rw_sp_edit_delete_user(UUID, UUID, VARCHAR, VARCHAR, BOOLEAN) TO app_user;
