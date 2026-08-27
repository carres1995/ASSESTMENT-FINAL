package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RowLevelSecurityTest extends AbstractIntegrationTest {

    @Test
    void nonMemberCannotReadChannelOrItsMessages() throws SQLException {
        String memberId;
        String outsiderId;
        String channelId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            memberId = insertUser(conn, "member@riwi.co");
            outsiderId = insertUser(conn, "outsider@riwi.co");
            channelId = insertChannel(conn, "private-channel");
            addMember(conn, channelId, memberId);
            insertMessage(conn, channelId, memberId, "secret business info");
            conn.commit();
        }

        // The member sees the channel and its message.
        try (Connection asMember = newAppUserConnection(memberId)) {
            assertTrue(canSeeChannel(asMember, channelId));
            assertEquals(1, countVisibleMessages(asMember, channelId));
            asMember.commit();
        }

        // The outsider — never added to rw_channel_members — sees neither, thanks to RLS.
        try (Connection asOutsider = newAppUserConnection(outsiderId)) {
            assertFalse(canSeeChannel(asOutsider, channelId));
            assertEquals(0, countVisibleMessages(asOutsider, channelId));
            asOutsider.commit();
        }
    }

    @Test
    void nonMemberCannotSelfGrantChannelMembership() throws SQLException {
        String memberId;
        String outsiderId;
        String channelId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            memberId = insertUser(conn, "member2@riwi.co");
            outsiderId = insertUser(conn, "outsider2@riwi.co");
            channelId = insertChannel(conn, "private-channel-2");
            addMember(conn, channelId, memberId);
            conn.commit();
        }

        // The outsider cannot INSERT into rw_channel_members to self-grant membership,
        // because app_user role has only SELECT on that table, not INSERT.
        try (Connection asOutsider = newAppUserConnection(outsiderId)) {
            assertThrows(SQLException.class, () -> {
                try (PreparedStatement ps = asOutsider.prepareStatement(
                        "INSERT INTO rw_channel_members (channel_id, user_id, role) VALUES (?::uuid, ?::uuid, 'member')")) {
                    ps.setString(1, channelId);
                    ps.setString(2, outsiderId);
                    ps.executeUpdate();
                }
            });
            asOutsider.rollback();
        }
    }

    private boolean canSeeChannel(Connection conn, String channelId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM rw_channels WHERE id = ?::uuid")) {
            ps.setString(1, channelId);
            ResultSet rs = ps.executeQuery();
            return rs.next();
        }
    }

    private int countVisibleMessages(Connection conn, String channelId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT count(*) AS c FROM rw_messages WHERE channel_id = ?::uuid")) {
            ps.setString(1, channelId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getInt("c");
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
