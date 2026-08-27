package com.riwi.messaging;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;

@Testcontainers
public abstract class AbstractIntegrationTest {

    protected static final String APP_USER_PASSWORD = "test_app_user_password";

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg15")
                    .withDatabaseName("rw_test")
                    .withUsername("test")
                    .withPassword("test");

    static {
        POSTGRES.start();
    }

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("app_user_password", APP_USER_PASSWORD))
                .load()
                .migrate();
    }

    protected Connection newConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    protected Connection newAppUserConnection(String actingUserId) throws SQLException {
        Connection conn = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "app_user", APP_USER_PASSWORD);
        conn.setAutoCommit(false);
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
            ps.setString(1, actingUserId);
            ps.executeQuery();
        }
        return conn;
    }
}
