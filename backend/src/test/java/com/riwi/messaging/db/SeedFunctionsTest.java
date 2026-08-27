package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SeedFunctionsTest extends AbstractIntegrationTest {

    @Test
    void createUserInsertsRowAndReturnsId() throws SQLException {
        String userId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            userId = callCreateUser(conn, "seed-user@riwi.co", "hashed-pw", "Seed User", "Engineer");
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            assertEquals("seed-user@riwi.co", fetchEmail(conn, userId));
            assertEquals("hashed-pw", fetchPasswordHash(conn, userId));
            assertEquals("Engineer", fetchPosition(conn, userId));
        }
    }

    @Test
    void createUserRejectsDuplicateActiveEmail() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            callCreateUser(conn, "dup-seed@riwi.co", "hash1", "First", "Role");
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            assertThrows(SQLException.class,
                    () -> callCreateUser(conn, "dup-seed@riwi.co", "hash2", "Second", "Role"));
            conn.rollback();
        }
    }

    @Test
    void createChannelCreatesChannelAndMakesCreatorAdmin() throws SQLException {
        String creatorId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            creatorId = insertUser(conn, "creator@riwi.co");
            conn.commit();
        }

        String channelId;
        try (Connection conn = newAppUserConnection(creatorId)) {
            channelId = callCreateChannel(conn, "seed-general", "group", creatorId);
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            assertEquals("seed-general", fetchChannelName(conn, channelId));
            assertEquals("admin", fetchMembershipRole(conn, channelId, creatorId));
        }
    }

    @Test
    void createChannelRejectsActorMismatch() throws SQLException {
        String creatorId;
        String impersonatorId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            creatorId = insertUser(conn, "real-creator@riwi.co");
            impersonatorId = insertUser(conn, "impersonator@riwi.co");
            conn.commit();
        }

        try (Connection conn = newAppUserConnection(impersonatorId)) {
            assertThrows(SQLException.class, () -> callCreateChannel(conn, "spoofed", "group", creatorId));
            conn.rollback();
        }
    }

    @Test
    void appUserCannotInsertChannelDirectly() throws SQLException {
        String userId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            userId = insertUser(conn, "direct-insert@riwi.co");
            conn.commit();
        }

        try (Connection conn = newAppUserConnection(userId)) {
            assertThrows(SQLException.class, () -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO rw_channels (name, type) VALUES ('bypass', 'group')")) {
                    ps.executeUpdate();
                }
            });
            conn.rollback();
        }
    }

    private String callCreateUser(Connection conn, String email, String passwordHash, String fullName, String position)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id FROM rw_fn_create_user(?, ?, ?, ?)")) {
            ps.setString(1, email);
            ps.setString(2, passwordHash);
            ps.setString(3, fullName);
            ps.setString(4, position);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private String callCreateChannel(Connection conn, String name, String type, String creatorId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id FROM rw_fn_create_channel(?, ?, ?::uuid)")) {
            ps.setString(1, name);
            ps.setString(2, type);
            ps.setString(3, creatorId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private String fetchEmail(Connection conn, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT email FROM rw_users WHERE id = ?::uuid")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            assertNotNull(rs);
            rs.next();
            return rs.getString("email");
        }
    }

    private String fetchPasswordHash(Connection conn, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT password_hash FROM rw_users WHERE id = ?::uuid")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("password_hash");
        }
    }

    private String fetchPosition(Connection conn, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT position FROM rw_users WHERE id = ?::uuid")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("position");
        }
    }

    private String fetchChannelName(Connection conn, String channelId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT name FROM rw_channels WHERE id = ?::uuid")) {
            ps.setString(1, channelId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("name");
        }
    }

    private String fetchMembershipRole(Connection conn, String channelId, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT role FROM rw_channel_members WHERE channel_id = ?::uuid AND user_id = ?::uuid")) {
            ps.setString(1, channelId);
            ps.setString(2, userId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("role");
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
}
