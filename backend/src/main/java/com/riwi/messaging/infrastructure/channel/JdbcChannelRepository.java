package com.riwi.messaging.infrastructure.channel;

import com.riwi.messaging.domain.channel.ChannelMembership;
import com.riwi.messaging.domain.channel.ChannelRepository;
import com.riwi.messaging.domain.channel.ChannelSummary;
import com.riwi.messaging.infrastructure.security.RlsSessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcChannelRepository implements ChannelRepository {

    private final JdbcClient jdbcClient;
    private final RlsSessionContext rlsSessionContext;

    public JdbcChannelRepository(JdbcClient jdbcClient, RlsSessionContext rlsSessionContext) {
        this.jdbcClient = jdbcClient;
        this.rlsSessionContext = rlsSessionContext;
    }

    @Override
    public List<ChannelSummary> findConversationsForUser(UUID userId) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT channel_id, channel_name, channel_type,
                               last_message_id, last_message_content, last_message_at, unread_count
                        FROM rw_v_user_conversations
                        ORDER BY last_message_at DESC NULLS LAST, channel_id DESC
                        """)
                .query((rs, rowNum) -> new ChannelSummary(
                        rs.getObject("channel_id", UUID.class),
                        rs.getString("channel_name"),
                        rs.getString("channel_type"),
                        rs.getObject("last_message_id", UUID.class),
                        rs.getString("last_message_content"),
                        rs.getTimestamp("last_message_at") == null
                                ? null : rs.getTimestamp("last_message_at").toInstant(),
                        rs.getLong("unread_count")))
                .list();
    }

    @Override
    public ChannelMembership addMember(UUID channelId, UUID actorId, UUID newMemberId) {
        rlsSessionContext.setCurrentUser(actorId);
        return jdbcClient.sql("""
                        SELECT channel_id, user_id, role
                        FROM rw_fn_add_channel_member(:channelId, :actorId, :newMemberId)
                        """)
                .param("channelId", channelId)
                .param("actorId", actorId)
                .param("newMemberId", newMemberId)
                .query((rs, rowNum) -> new ChannelMembership(
                        rs.getObject("channel_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("role")))
                .single();
    }

    @Override
    public Optional<UUID> findIdByNameForUser(UUID userId, String name) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("SELECT id FROM rw_channels WHERE name = :name")
                .param("name", name)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .optional();
    }

    @Override
    public UUID create(String name, String type, UUID creatorId) {
        rlsSessionContext.setCurrentUser(creatorId);
        return jdbcClient.sql("SELECT id FROM rw_fn_create_channel(:name, :type, :creatorId)")
                .param("name", name)
                .param("type", type)
                .param("creatorId", creatorId)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .single();
    }

    @Override
    public Optional<UUID> findDirectChannelBetween(UUID userId, UUID peerId) {
        rlsSessionContext.setCurrentUser(userId);
        return jdbcClient.sql("""
                        SELECT c.id
                        FROM rw_channels c
                        JOIN rw_channel_members cm ON cm.channel_id = c.id AND cm.user_id = :peerId
                        WHERE c.type = 'direct'
                        """)
                .param("peerId", peerId)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .optional();
    }
}