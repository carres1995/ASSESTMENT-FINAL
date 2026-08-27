package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoreTablesTest extends AbstractIntegrationTest {

    @Test
    void insertsUserChannelMembershipAndMessage() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "carlos@riwi.co");
            String channelId = insertChannel(conn, "general", "group");
            addMember(conn, channelId, userId, "admin");
            String messageId = insertMessage(conn, channelId, userId, "hello team");
            conn.commit();

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT status, deleted_at FROM rw_messages WHERE id = ?::uuid")) {
                ps.setString(1, messageId);
                ResultSet rs = ps.executeQuery();
                assertEquals(true, rs.next());
                assertEquals("sent", rs.getString("status"));
                assertEquals(null, rs.getTimestamp("deleted_at"));
            }
        }
    }

    @Test
    void emailUniqueOnlyAmongActiveUsers() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "dup@riwi.co");
            // A second insert with the same email must fail while the first is active.
            assertThrows(SQLException.class, () -> insertUser(conn, "dup@riwi.co"));
            conn.rollback();

            // Soft-delete the user, then the email becomes reusable.
            conn.setAutoCommit(false);
            String activeUserId = insertUser(conn, "dup2@riwi.co");
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE rw_users SET deleted_at = now() WHERE id = ?::uuid")) {
                ps.setString(1, activeUserId);
                ps.executeUpdate();
            }
            insertUser(conn, "dup2@riwi.co"); // must succeed now
            conn.commit();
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

    private String insertChannel(Connection conn, String name, String type) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channels (name, type) VALUES (?, ?) RETURNING id")) {
            ps.setString(1, name);
            ps.setString(2, type);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void addMember(Connection conn, String channelId, String userId, String role) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id, role) VALUES (?::uuid, ?::uuid, ?)")) {
            ps.setString(1, channelId);
            ps.setString(2, userId);
            ps.setString(3, role);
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
}
