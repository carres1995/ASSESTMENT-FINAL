package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class UserDirectoryFunctionsTest extends AbstractIntegrationTest {

    @Test
    void findUserByIdReturnsMatchingRow() throws SQLException {
        String userId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            userId = insertUser(conn, "directory-target@riwi.co", "Directory Target", "QA");
            conn.commit();
        }

        try (Connection conn = newConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT email, full_name, position FROM rw_fn_find_user_by_id(?::uuid)")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            assertEquals(true, rs.next());
            assertEquals("directory-target@riwi.co", rs.getString("email"));
            assertEquals("Directory Target", rs.getString("full_name"));
            assertEquals("QA", rs.getString("position"));
        }
    }

    @Test
    void findUserByIdReturnsNoRowsForUnknownId() throws SQLException {
        try (Connection conn = newConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT 1 FROM rw_fn_find_user_by_id(?::uuid)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ResultSet rs = ps.executeQuery();
            assertFalse(rs.next());
        }
    }

    private String insertUser(Connection conn, String email, String fullName, String position) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_users (email, password_hash, full_name, position) VALUES (?, 'hash', ?, ?) RETURNING id")) {
            ps.setString(1, email);
            ps.setString(2, fullName);
            ps.setString(3, position);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }
}
