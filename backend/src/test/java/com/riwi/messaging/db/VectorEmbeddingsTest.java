package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VectorEmbeddingsTest extends AbstractIntegrationTest {

    @Test
    void triggerCreatesAndUpdatesSearchVectorOnMessageChanges() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "search@riwi.co");
            String channelId = insertChannel(conn, "general");
            addMember(conn, channelId, userId);
            String messageId = insertMessage(conn, channelId, userId, "revisar el despliegue de docker");
            conn.commit();

            assertTrue(tsvectorMatches(conn, messageId, "despliegue"));

            updateMessageContent(conn, messageId, "revisar el pipeline de integracion continua");
            conn.commit();

            assertTrue(tsvectorMatches(conn, messageId, "pipeline"));
            assertEquals(false, tsvectorMatches(conn, messageId, "despliegue"));
        }
    }

    private boolean tsvectorMatches(Connection conn, String messageId, String term) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT content_tsvector @@ plainto_tsquery('spanish', ?) AS matches " +
                "FROM rw_message_embeddings WHERE message_id = ?::uuid")) {
            ps.setString(1, term);
            ps.setString(2, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getBoolean("matches");
        }
    }

    private String insertUser(Connection conn, String email) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_users (email, password_hash, full_name) VALUES (?, 'hash', 'Test User') RETURNING id")) {
            ps.setString(1, email);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private String insertChannel(Connection conn, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channels (name, type) VALUES (?, 'group') RETURNING id")) {
            ps.setString(1, name);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void addMember(Connection conn, String channelId, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id, role) VALUES (?::uuid, ?::uuid, 'member')")) {
            ps.setString(1, channelId);
            ps.setString(2, userId);
            ps.executeUpdate();
        }
    }

    private String insertMessage(Connection conn, String channelId, String senderId, String content) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content, status) VALUES (?::uuid, ?::uuid, ?, 'sent') RETURNING id")) {
            ps.setString(1, channelId);
            ps.setString(2, senderId);
            ps.setString(3, content);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void updateMessageContent(Connection conn, String messageId, String newContent) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE rw_messages SET content = ?, updated_at = now() WHERE id = ?::uuid")) {
            ps.setString(1, newContent);
            ps.setString(2, messageId);
            ps.executeUpdate();
        }
    }
}
