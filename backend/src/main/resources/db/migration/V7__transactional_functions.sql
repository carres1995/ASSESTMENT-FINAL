CREATE OR REPLACE FUNCTION rw_fn_send_message(
    p_channel_id UUID,
    p_sender_id UUID,
    p_content TEXT
) RETURNS rw_messages
LANGUAGE plpgsql
AS $$
DECLARE
    v_message rw_messages;
BEGIN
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
AS $$
DECLARE
    v_message rw_messages;
BEGIN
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
AS $$
DECLARE
    v_sender_id UUID;
BEGIN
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

GRANT EXECUTE ON FUNCTION rw_fn_send_message(UUID, UUID, TEXT) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_edit_message(UUID, UUID, TEXT) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_delete_message(UUID, UUID) TO app_user;
