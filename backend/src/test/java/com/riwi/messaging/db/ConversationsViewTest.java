package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConversationsViewTest extends AbstractIntegrationTest {

    @Test
    void viewOnlyShowsChannelsForTheActingUserWithCorrectUnreadCount() throws SQLException {
        String memberA;
        String memberB;
        String channelId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            memberA = insertUser(conn, "a@riwi.co");
            memberB = insertUser(conn, "b@riwi.co");
            channelId = insertChannel(conn, "team-chat");
            addMember(conn, channelId, memberA);
            addMember(conn, channelId, memberB);
            insertMessage(conn, channelId, memberA, "first message");
            insertMessage(conn, channelId, memberA, "second message");
            conn.commit();
        }

        try (Connection asA = newAppUserConnection(memberA)) {
            try (PreparedStatement ps = asA.prepareStatement(
                    "SELECT channel_name, unread_count FROM rw_v_user_conversations WHERE channel_id = ?::uuid")) {
                ps.setString(1, channelId);
                ResultSet rs = ps.executeQuery();
                assertEquals(true, rs.next());
                assertEquals("team-chat", rs.getString("channel_name"));
                // memberA sent both messages, so they count as unread only for memberB.
                assertEquals(0, rs.getInt("unread_count"));
                assertEquals(false, rs.next());
            }
            asA.commit();
        }

        try (Connection asB = newAppUserConnection(memberB)) {
            try (PreparedStatement ps = asB.prepareStatement(
                    "SELECT unread_count FROM rw_v_user_conversations WHERE channel_id = ?::uuid")) {
                ps.setString(1, channelId);
                ResultSet rs = ps.executeQuery();
                assertEquals(true, rs.next());
                assertEquals(2, rs.getInt("unread_count"));
                assertEquals(false, rs.next());
            }
            asB.commit();
        }

        String outsider;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            outsider = insertUser(conn, "outsider2@riwi.co");
            conn.commit();
        }
        try (Connection asOutsider = newAppUserConnection(outsider)) {
            try (PreparedStatement ps = asOutsider.prepareStatement(
                    "SELECT count(*) AS c FROM rw_v_user_conversations WHERE channel_id = ?::uuid")) {
                ps.setString(1, channelId);
                ResultSet rs = ps.executeQuery();
                rs.next();
                assertEquals(0, rs.getInt("c"));
            }
            asOutsider.commit();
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

    private void insertMessage(Connection conn, String channelId, String senderId, String content) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content, status) VALUES (?::uuid, ?::uuid, ?, 'sent')")) {
            ps.setString(1, channelId);
            ps.setString(2, senderId);
            ps.setString(3, content);
            ps.executeUpdate();
        }
    }
}
