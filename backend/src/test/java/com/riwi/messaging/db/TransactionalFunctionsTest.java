package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransactionalFunctionsTest extends AbstractIntegrationTest {

    @Test
    void nonMemberCannotSendAndNoPartialRowIsLeftBehind() throws SQLException {
        String channelId;
        String outsiderId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String memberId = insertUser(conn, "member3@riwi.co");
            outsiderId = insertUser(conn, "outsider3@riwi.co");
            channelId = insertChannel(conn, "restricted");
            addMember(conn, channelId, memberId);
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            assertThrows(SQLException.class, () -> callSendMessage(conn, channelId, outsiderId, "should not land"));
            conn.rollback();
        }

        try (Connection conn = newConnection()) {
            assertEquals(0, countMessages(conn, channelId));
        }
    }

    @Test
    void memberCanSendAndEditPreservesHistoryAndDeleteIsSoft() throws SQLException {
        String channelId;
        String userId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            userId = insertUser(conn, "editor@riwi.co");
            channelId = insertChannel(conn, "editable");
            addMember(conn, channelId, userId);
            conn.commit();
        }

        String messageId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            messageId = callSendMessage(conn, channelId, userId, "original text");
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            callEditMessage(conn, messageId, userId, "corrected text");
            conn.commit();
        }
        try (Connection conn = newConnection()) {
            assertEquals("corrected text", fetchContent(conn, messageId));
            assertEquals(1, countEditHistory(conn, messageId));
            assertEquals("original text", fetchHistoryPreviousContent(conn, messageId));
        }

        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            callDeleteMessage(conn, messageId, userId);
            conn.commit();
        }
        try (Connection conn = newConnection()) {
            assertEquals("corrected text", fetchContent(conn, messageId)); // content preserved
            assertEquals(true, isMessageDeleted(conn, messageId));
        }
    }

    private String callSendMessage(Connection conn, String channelId, String senderId, String content) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT (rw_fn_send_message(?::uuid, ?::uuid, ?)).id")) {
            ps.setString(1, channelId);
            ps.setString(2, senderId);
            ps.setString(3, content);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString(1);
        }
    }

    private void callEditMessage(Connection conn, String messageId, String actorId, String newContent) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT rw_fn_edit_message(?::uuid, ?::uuid, ?)")) {
            ps.setString(1, messageId);
            ps.setString(2, actorId);
            ps.setString(3, newContent);
            ps.executeQuery();
        }
    }

    private void callDeleteMessage(Connection conn, String messageId, String actorId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT rw_fn_delete_message(?::uuid, ?::uuid)")) {
            ps.setString(1, messageId);
            ps.setString(2, actorId);
            ps.executeQuery();
        }
    }

    private int countMessages(Connection conn, String channelId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT count(*) AS c FROM rw_messages WHERE channel_id = ?::uuid")) {
            ps.setString(1, channelId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getInt("c");
        }
    }

    private String fetchContent(Connection conn, String messageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT content FROM rw_messages WHERE id = ?::uuid")) {
            ps.setString(1, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("content");
        }
    }

    private int countEditHistory(Connection conn, String messageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT count(*) AS c FROM rw_message_edit_history WHERE message_id = ?::uuid")) {
            ps.setString(1, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getInt("c");
        }
    }

    private String fetchHistoryPreviousContent(Connection conn, String messageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT previous_content FROM rw_message_edit_history WHERE message_id = ?::uuid")) {
            ps.setString(1, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("previous_content");
        }
    }

    private boolean isMessageDeleted(Connection conn, String messageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT deleted_at FROM rw_messages WHERE id = ?::uuid")) {
            ps.setString(1, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getTimestamp("deleted_at") != null;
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
}
