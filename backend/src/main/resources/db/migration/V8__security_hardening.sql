-- Requirement 3/4/8: message content and metadata must be as strictly
-- protected as rw_messages itself. These three tables were created before
-- Task 5 decided what RLS covers; the final whole-branch review caught that
-- app_user could read every message's search vector, edit history, and
-- copilot responses across ALL channels, not just ones it's a member of.

ALTER TABLE rw_message_embeddings ENABLE ROW LEVEL SECURITY;
CREATE POLICY rw_message_embeddings_by_membership ON rw_message_embeddings
    USING (message_id IN (
        SELECT id FROM rw_messages
        WHERE channel_id IN (
            SELECT channel_id FROM rw_channel_members
            WHERE user_id = current_setting('app.current_user_id', true)::uuid
        )
    ));

ALTER TABLE rw_message_edit_history ENABLE ROW LEVEL SECURITY;
CREATE POLICY rw_message_edit_history_by_membership ON rw_message_edit_history
    USING (message_id IN (
        SELECT id FROM rw_messages
        WHERE channel_id IN (
            SELECT channel_id FROM rw_channel_members
            WHERE user_id = current_setting('app.current_user_id', true)::uuid
        )
    ));

ALTER TABLE rw_copilot_queries ENABLE ROW LEVEL SECURITY;
CREATE POLICY rw_copilot_queries_by_owner ON rw_copilot_queries
    USING (user_id = current_setting('app.current_user_id', true)::uuid);

-- Fix: an edited message's semantic embedding must not silently go stale.
-- Setting embedding = NULL on every content change makes "needs re-embedding"
-- exactly WHERE embedding IS NULL for a future backend job to pick up.
CREATE OR REPLACE FUNCTION rw_fn_sync_message_search_vector() RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO rw_message_embeddings (message_id, content_tsvector, updated_at)
    VALUES (NEW.id, to_tsvector('spanish', NEW.content), now())
    ON CONFLICT (message_id) DO UPDATE
        SET content_tsvector = to_tsvector('spanish', NEW.content),
            embedding = NULL,
            updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

ALTER TABLE rw_message_embeddings ALTER COLUMN content_tsvector SET NOT NULL;

ALTER VIEW rw_v_user_conversations SET (security_invoker = true);

COMMENT ON CONSTRAINT rw_refresh_tokens_user_id_fkey ON rw_refresh_tokens IS
    'ON DELETE CASCADE: a refresh token has no meaning once its owning user is gone.';
COMMENT ON CONSTRAINT rw_refresh_tokens_rotated_from_id_fkey ON rw_refresh_tokens IS
    'ON DELETE SET NULL: preserves later tokens in a rotation chain if an earlier one is purged, instead of cascading the deletion forward.';
COMMENT ON CONSTRAINT rw_copilot_queries_user_id_fkey ON rw_copilot_queries IS
    'ON DELETE CASCADE: matches the assessment MVP scope (see DECISIONS.md) -- a deleted user''s copilot query log is deleted with them.';
COMMENT ON CONSTRAINT rw_copilot_queries_channel_id_fkey ON rw_copilot_queries IS
    'ON DELETE SET NULL: a copilot query remains a valid record of the user''s consumption even if the channel it referenced is later removed.';
