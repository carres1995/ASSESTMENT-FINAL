package com.riwi.messaging;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;

/**
 * Connects to a long-lived pgvector/pgvector:pg15 container started manually
 * via {@code docker run} (see README.md "Running tests" section), not one
 * managed by Testcontainers. On this environment, Testcontainers' own
 * Docker-API client (docker-java) cannot reach the daemon — Docker Desktop
 * returns an empty/malformed /info response to it specifically, even though
 * the same daemon is reachable and healthy over plain JDBC/HTTP. Flyway only
 * needs a JDBC connection, not Docker API access, so cleaning and
 * re-migrating the schema per test class reproduces the isolation a fresh
 * Testcontainers instance would give, without depending on the broken path.
 */
public abstract class AbstractIntegrationTest {

    protected static final String APP_USER_PASSWORD = "test_app_user_password";

    private static final String JDBC_URL = "jdbc:postgresql://localhost:55432/rw_test";
    private static final String DB_USERNAME = "test";
    private static final String DB_PASSWORD = "test";

    @BeforeAll
    static void migrate() {
        Flyway flyway = Flyway.configure()
                .dataSource(JDBC_URL, DB_USERNAME, DB_PASSWORD)
                .locations("classpath:db/migration")
                .placeholders(Map.of("app_user_password", APP_USER_PASSWORD))
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();
    }

    protected Connection newConnection() throws SQLException {
        return DriverManager.getConnection(JDBC_URL, DB_USERNAME, DB_PASSWORD);
    }

    protected Connection newAppUserConnection(String actingUserId) throws SQLException {
        Connection conn = DriverManager.getConnection(JDBC_URL, "app_user", APP_USER_PASSWORD);
        conn.setAutoCommit(false);
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
            ps.setString(1, actingUserId);
            ps.executeQuery();
        }
        return conn;
    }
}
