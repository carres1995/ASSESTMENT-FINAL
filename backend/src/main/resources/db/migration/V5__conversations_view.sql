CREATE VIEW rw_v_user_conversations AS
SELECT
    cm.user_id,
    c.id AS channel_id,
    c.name AS channel_name,
    c.type AS channel_type,
    lm.id AS last_message_id,
    lm.content AS last_message_content,
    lm.created_at AS last_message_at,
    (
        SELECT count(*)
        FROM rw_messages m
        WHERE m.channel_id = c.id
          AND m.deleted_at IS NULL
          AND m.sender_id <> cm.user_id
          AND NOT EXISTS (
              SELECT 1 FROM rw_message_read_status rs
              WHERE rs.message_id = m.id AND rs.user_id = cm.user_id
          )
    ) AS unread_count
FROM rw_channel_members cm
JOIN rw_channels c ON c.id = cm.channel_id
LEFT JOIN LATERAL (
    SELECT id, content, created_at
    FROM rw_messages m2
    WHERE m2.channel_id = c.id AND m2.deleted_at IS NULL
    ORDER BY m2.created_at DESC, m2.id DESC
    LIMIT 1
) lm ON true
-- Explicit filter, not left implicit: rw_channel_members itself has no RLS,
-- so without this WHERE the view would return every member's row for a
-- channel the caller can merely see via rw_channels' RLS policy.
WHERE cm.user_id = current_setting('app.current_user_id', true)::uuid;

GRANT SELECT ON rw_v_user_conversations TO app_user;
