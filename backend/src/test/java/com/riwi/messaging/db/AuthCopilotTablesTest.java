package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthCopilotTablesTest extends AbstractIntegrationTest {

    @Test
    void onlyOneSystemPromptCanBeActiveAtOnce() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            insertPrompt(conn, 1, "You are the RIWI copilot v1.", true);
            conn.commit();

            conn.setAutoCommit(false);
            assertThrows(SQLException.class, () -> insertPrompt(conn, 2, "You are the RIWI copilot v2.", true));
            conn.rollback();
        }
    }

    @Test
    void refreshTokenHashMustBeUnique() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "auth@riwi.co");
            insertRefreshToken(conn, userId, "same-hash");
            conn.commit();

            conn.setAutoCommit(false);
            assertThrows(SQLException.class, () -> insertRefreshToken(conn, userId, "same-hash"));
            conn.rollback();
        }
    }

    private void insertPrompt(Connection conn, int version, String content, boolean active) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_system_prompts (version, content, is_active) VALUES (?, ?, ?)")) {
            ps.setInt(1, version);
            ps.setString(2, content);
            ps.setBoolean(3, active);
            ps.executeUpdate();
        }
    }

    private String insertUser(Connection conn, String email) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_users (email, password_hash, full_name) VALUES (?, 'hash', 'Test User') RETURNING id")) {
            ps.setString(1, email);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void insertRefreshToken(Connection conn, String userId, String tokenHash) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_refresh_tokens (user_id, token_hash, expires_at) VALUES (?::uuid, ?, now() + interval '7 days')")) {
            ps.setString(1, userId);
            ps.setString(2, tokenHash);
            ps.executeUpdate();
        }
    }
}
