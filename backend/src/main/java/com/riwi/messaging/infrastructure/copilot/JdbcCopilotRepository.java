package com.riwi.messaging.infrastructure.copilot;

import com.riwi.messaging.domain.copilot.CopilotRepository;
import com.riwi.messaging.domain.copilot.RetrievedMessage;
import com.riwi.messaging.infrastructure.security.RlsSessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;


import java.util.List;
import java.util.UUID;

@Repository
public class JdbcCopilotRepository implements CopilotRepository {

    // Cosine distance is 1 - cosine similarity; above this, a "nearest"
    // neighbor is still unrelated to the query and must not be treated as
    // authorized context (Req 8's honesty requirement -- without this floor,
    // ORDER BY ... LIMIT always returns the top-N rows regardless of how far
    // they actually are from the query).
    private static final double MAX_COSINE_DISTANCE = 0.85;

    private final JdbcClient jdbcClient;
    private final RlsSessionContext rlsSessionContext;

    public JdbcCopilotRepository(JdbcClient jdbcClient, RlsSessionContext rlsSessionContext) {
        this.jdbcClient = jdbcClient;
        this.rlsSessionContext = rlsSessionContext;
    }

    @Override
    public List<RetrievedMessage> retrieve(UUID userId, List<Float> queryEmbedding, int limit) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT m.id, m.channel_id, c.name AS channel_name,
                               m.sender_id, u.full_name, m.content, m.created_at
                        FROM rw_messages m
                        JOIN rw_message_embeddings e ON e.message_id = m.id
                        JOIN rw_channels c ON c.id = m.channel_id
                        JOIN rw_users u ON u.id = m.sender_id
                        WHERE m.deleted_at IS NULL
                          AND e.embedding IS NOT NULL
                          AND (e.embedding <=> :queryEmbedding::vector) < :maxDistance
                          AND EXISTS (
                              SELECT 1 FROM rw_channel_members cm
                              WHERE cm.channel_id = m.channel_id AND cm.user_id = :userId
                          )
                        ORDER BY e.embedding <=> :queryEmbedding::vector
                        LIMIT :limit
                        """)
                .param("userId", userId)
                .param("queryEmbedding", PgVectorFormat.toLiteral(queryEmbedding))
                .param("maxDistance", MAX_COSINE_DISTANCE)
                .param("limit", limit)
                .query((rs, rowNum) -> new RetrievedMessage(
                        rs.getObject("id", UUID.class),
                        rs.getObject("channel_id", UUID.class),
                        rs.getString("channel_name"),
                        rs.getObject("sender_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("content"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    @Override
    public String activeSystemPrompt() {
        return jdbcClient.sql("""
                        SELECT content FROM rw_system_prompts
                        WHERE is_active = true
                        ORDER BY version DESC
                        LIMIT 1
                        """)
                .query(String.class)
                .optional()
                .orElse("Answer only from the authorized context. Say when context is insufficient.");
    }

    @Override
    public void logQuery(UUID userId, String query, String response, int tokensUsed) {
        jdbcClient.sql("""
                        INSERT INTO rw_copilot_queries (user_id, query, response, tokens_used)
                        VALUES (:userId, :query, :response, :tokensUsed)
                        """)
                .param("userId", userId)
                .param("query", query)
                .param("response", response)
                .param("tokensUsed", tokensUsed)
                .update();
    }
}