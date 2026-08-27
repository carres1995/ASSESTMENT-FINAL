DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_user') THEN
        CREATE ROLE app_user LOGIN PASSWORD '${app_user_password}' NOBYPASSRLS;
    END IF;
END $$;

-- Converge pre-existing role to correct state regardless of whether it was just created or already existed.
ALTER ROLE app_user NOBYPASSRLS;
ALTER ROLE app_user PASSWORD '${app_user_password}';

GRANT USAGE ON SCHEMA public TO app_user;
GRANT SELECT, INSERT, UPDATE ON
    rw_users, rw_channels, rw_messages,
    rw_message_edit_history, rw_message_read_status, rw_message_embeddings,
    rw_refresh_tokens, rw_copilot_queries
    TO app_user;
-- SELECT only: INSERT/UPDATE would let a connection self-grant membership in any channel, defeating the RLS policies below that trust this table. Membership changes are deferred to a future SECURITY DEFINER function.
GRANT SELECT ON rw_channel_members TO app_user;
GRANT SELECT ON rw_system_prompts TO app_user;

ALTER TABLE rw_channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE rw_messages ENABLE ROW LEVEL SECURITY;

-- No WITH CHECK given: Postgres reuses USING for both read and write when a
-- policy has no FOR clause, so this also blocks inserting a message into
-- (or reading a channel from) a channel the actor is not a member of —
-- defense in depth alongside the explicit checks inside rw_fn_send_message.
CREATE POLICY rw_channels_by_membership ON rw_channels
    USING (id IN (
        SELECT channel_id FROM rw_channel_members
        WHERE user_id = current_setting('app.current_user_id', true)::uuid
    ));

CREATE POLICY rw_messages_by_membership ON rw_messages
    USING (channel_id IN (
        SELECT channel_id FROM rw_channel_members
        WHERE user_id = current_setting('app.current_user_id', true)::uuid
    ));
