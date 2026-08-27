package com.riwi.messaging.infrastructure.message;

import com.riwi.messaging.domain.message.Message;
import com.riwi.messaging.domain.message.MessageRepository;
import com.riwi.messaging.domain.message.MessageSearchResult;
import com.riwi.messaging.infrastructure.copilot.PgVectorFormat;
import com.riwi.messaging.infrastructure.security.RlsSessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcMessageRepository implements MessageRepository {

    private final JdbcClient jdbcClient;
    private final RlsSessionContext rlsSessionContext;

    public JdbcMessageRepository(JdbcClient jdbcClient, RlsSessionContext rlsSessionContext) {
        this.jdbcClient = jdbcClient;
        this.rlsSessionContext = rlsSessionContext;
    }

    @Override
    public List<Message> findHistory(UUID userId, UUID channelId, Instant cursorCreatedAt, UUID cursorId, int limit) {
        rlsSessionContext.setCurrentUser(userId);
        var query = jdbcClient.sql("""
                        SELECT m.id, m.channel_id, m.sender_id, u.full_name, m.content, m.status, m.created_at
                        FROM rw_messages m
                        JOIN rw_users u ON u.id = m.sender_id
                        WHERE m.channel_id = :channelId
                          AND m.deleted_at IS NULL
                                                    AND EXISTS (
                                                            SELECT 1 FROM rw_channel_members cm
                                                            WHERE cm.channel_id = m.channel_id AND cm.user_id = :userId
                                                    )
                         AND (CAST(:cursorCreatedAt AS timestamptz) IS NULL
                             OR (m.created_at, m.id) < (
                                CAST(:cursorCreatedAt AS timestamptz),
                                CAST(:cursorId AS uuid)))
                        ORDER BY m.created_at DESC, m.id DESC
                        LIMIT :limit
                        """)
                .param("channelId", channelId)
                .param("userId", userId)
                .param("cursorCreatedAt", cursorCreatedAt == null ? null : Timestamp.from(cursorCreatedAt))
                .param("cursorId", cursorId)
                .param("limit", limit);
        return query.query(this::mapMessage).list();
    }

    @Override
    public Message send(UUID userId, UUID channelId, String content) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT m.id, m.channel_id, m.sender_id, u.full_name, m.content, m.status, m.created_at
                        FROM rw_fn_send_message(:channelId, :senderId, :content) m
                        JOIN rw_users u ON u.id = m.sender_id
                        """)
                .param("channelId", channelId)
                .param("senderId", userId)
                .param("content", content)
                .query(this::mapMessage)
                .single();
    }

    @Override
    public Message edit(UUID userId, UUID messageId, String content) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT m.id, m.channel_id, m.sender_id, u.full_name, m.content, m.status, m.created_at
                        FROM rw_fn_edit_message(:messageId, :actorId, :content) m
                        JOIN rw_users u ON u.id = m.sender_id
                        """)
                .param("messageId", messageId)
                .param("actorId", userId)
                .param("content", content)
                .query(this::mapMessage)
                .single();
    }

    @Override
    public void delete(UUID userId, UUID messageId) {
        rlsSessionContext.setCurrentUser(userId);
        jdbcClient.sql("SELECT rw_fn_delete_message(:messageId, :actorId)")
                .param("messageId", messageId)
                .param("actorId", userId)
                .query((rs, rowNum) -> rs.getObject(1))
                .list();
    }

    @Override
    public List<MessageSearchResult> search(
            UUID userId, String query, Instant cursorCreatedAt, UUID cursorId, int limit) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT m.id, m.channel_id, c.name AS channel_name,
                               m.sender_id, u.full_name, m.content,
                               ts_headline('spanish', m.content,
                                   plainto_tsquery('spanish', :query),
                                   'StartSel=<mark>,StopSel=</mark>') AS highlighted_content,
                               m.created_at
                        FROM rw_messages m
                        JOIN rw_channels c ON c.id = m.channel_id
                        JOIN rw_users u ON u.id = m.sender_id
                        JOIN rw_message_embeddings e ON e.message_id = m.id
                        WHERE m.deleted_at IS NULL
                          AND e.content_tsvector @@ plainto_tsquery('spanish', :query)
                          AND EXISTS (
                              SELECT 1 FROM rw_channel_members cm
                              WHERE cm.channel_id = m.channel_id AND cm.user_id = :userId
                          )
                          AND (CAST(:cursorCreatedAt AS timestamptz) IS NULL
                               OR (m.created_at, m.id) < (
                                   CAST(:cursorCreatedAt AS timestamptz),
                                   CAST(:cursorId AS uuid)))
                        ORDER BY m.created_at DESC, m.id DESC
                        LIMIT :limit
                        """)
                .param("userId", userId)
                .param("query", query)
                .param("cursorCreatedAt", cursorCreatedAt == null ? null : Timestamp.from(cursorCreatedAt))
                .param("cursorId", cursorId)
                .param("limit", limit)
                .query((rs, rowNum) -> new MessageSearchResult(
                        rs.getObject("id", UUID.class),
                        rs.getObject("channel_id", UUID.class),
                        rs.getString("channel_name"),
                        rs.getObject("sender_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("content"),
                        rs.getString("highlighted_content"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    @Override
    public void updateEmbedding(UUID messageId, List<Float> embedding) {
        jdbcClient.sql("UPDATE rw_message_embeddings SET embedding = :embedding::vector WHERE message_id = :messageId")
                .param("embedding", PgVectorFormat.toLiteral(embedding))
                .param("messageId", messageId)
                .update();
    }

    private Message mapMessage(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new Message(
                rs.getObject("id", UUID.class),
                rs.getObject("channel_id", UUID.class),
                rs.getObject("sender_id", UUID.class),
                rs.getString("full_name"),
                rs.getString("content"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant());
    }
}