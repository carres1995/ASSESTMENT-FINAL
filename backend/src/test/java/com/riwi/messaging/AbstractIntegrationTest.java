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

    // escapeSyntaxCallMode=call: pgjdbc's default ("select") always rewrites the
    // JDBC {call ...} escape into "SELECT * FROM proc(...)", which fails for real
    // PostgreSQL PROCEDUREs (only FUNCTIONs are invocable that way). Stored
    // procedures called via CallableStatement (see StoredProceduresTest) need the
    // driver to emit an actual CALL statement instead.
    // stringtype=unspecified: without it, pgjdbc binds Java Strings as VARCHAR,
    // and PostgreSQL's routine-overload resolution (CALL proc(...)) has no
    // implicit VARCHAR->UUID cast, so passing a UUID string straight into a
    // CallableStatement param (as StoredProceduresTest does, with no ::uuid cast
    // available in {call ...} placeholders) fails to resolve. Binding as the
    // "unknown" pseudo-type instead lets PostgreSQL infer the parameter type
    // from the procedure signature, same as it already does for literals.
    private static final String JDBC_URL = System.getenv().getOrDefault(
            "TEST_DB_JDBC_URL",
            "jdbc:postgresql://localhost:55432/rw_test?escapeSyntaxCallMode=call&stringtype=unspecified");
    private static final String DB_USERNAME = System.getenv().getOrDefault("TEST_DB_USERNAME", "test");
    private static final String DB_PASSWORD = System.getenv().getOrDefault("TEST_DB_PASSWORD", "test");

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
