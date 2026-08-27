package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// AbstractIntegrationTest truncates the schema once per class (@BeforeAll), not
// per method, so getUsersReturnsAPageViaRefCursor's unscoped user count must run
// before editDeleteUserEnforcesSelfServiceAndSoftDeletes commits its own users
// (one of which, "other@riwi.co", is never soft-deleted and would otherwise leak
// into the count). Pinned to declaration order; no test logic/assertions changed.
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StoredProceduresTest extends AbstractIntegrationTest {

    @Test
    @Order(1)
    void getUsersReturnsAPageViaRefCursor() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            insertUser(conn, "u1@riwi.co");
            insertUser(conn, "u2@riwi.co");
            conn.commit();

            conn.setAutoCommit(false);
            try (CallableStatement cs = conn.prepareCall(
                    "{call rw_sp_get_users(?, ?, ?, ?)}")) {
                cs.setInt(1, 10);
                cs.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
                cs.setNull(3, Types.OTHER);
                // PostgreSQL's JDBC driver expects Types.OTHER for a refcursor
                // OUT parameter, not Types.REF_CURSOR (unreliable on pgjdbc) —
                // the driver detects the refcursor OID and hands back a ResultSet.
                cs.registerOutParameter(4, Types.OTHER);
                cs.execute();
                try (ResultSet rs = (ResultSet) cs.getObject(4)) {
                    int count = 0;
                    while (rs.next()) count++;
                    assertEquals(2, count);
                }
            }
            conn.commit();
        }
    }

    @Test
    @Order(2)
    void editDeleteUserEnforcesSelfServiceAndSoftDeletes() throws SQLException {
        String userId;
        String otherUserId;
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            userId = insertUser(conn, "self@riwi.co");
            otherUserId = insertUser(conn, "other@riwi.co");
            conn.commit();
        }

        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            // Another actor cannot edit this user.
            assertThrows(SQLException.class, () -> callEditDelete(conn, userId, otherUserId, "New Name", null, false));
            conn.rollback();

            // Self-edit succeeds.
            conn.setAutoCommit(false);
            callEditDelete(conn, userId, userId, "New Name", "Engineer", false);
            conn.commit();
            assertEquals("New Name", fetchFullName(conn, userId));

            // Self-delete succeeds and soft-deletes.
            conn.setAutoCommit(false);
            callEditDelete(conn, userId, userId, null, null, true);
            conn.commit();
            assertEquals(true, isDeleted(conn, userId));
        }
    }

    private void callEditDelete(Connection conn, String userId, String actorId, String name, String position, boolean delete) throws SQLException {
        try (CallableStatement cs = conn.prepareCall("{call rw_sp_edit_delete_user(?, ?, ?, ?, ?)}")) {
            cs.setString(1, userId);
            cs.setString(2, actorId);
            if (name == null) cs.setNull(3, Types.VARCHAR); else cs.setString(3, name);
            if (position == null) cs.setNull(4, Types.VARCHAR); else cs.setString(4, position);
            cs.setBoolean(5, delete);
            cs.execute();
        }
    }

    private String fetchFullName(Connection conn, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT full_name FROM rw_users WHERE id = ?::uuid")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("full_name");
        }
    }

    private boolean isDeleted(Connection conn, String userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT deleted_at FROM rw_users WHERE id = ?::uuid")) {
            ps.setString(1, userId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            Timestamp deletedAt = rs.getTimestamp("deleted_at");
            return deletedAt != null;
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
