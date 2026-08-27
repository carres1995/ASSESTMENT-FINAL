# Database Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stand up the full PostgreSQL schema (tables, RLS, functions, procedures, view, trigger) for the RIWI messaging platform on the real Supabase database, with every piece verified by an automated test against a real PostgreSQL instance (Testcontainers, `pgvector/pgvector:pg15` — the same engine as production).

**Architecture:** Flyway-versioned SQL migrations under `backend/src/main/resources/db/migration/`, applied to a Testcontainers Postgres in tests and to Supabase in real deployment. No Spring context is booted yet — this sub-project only needs a datasource, so tests talk to the database with plain JDBC. The Spring Boot application layer (Clean Architecture, use cases, REST/WebSocket) is a separate, later plan.

**Tech Stack:** Java 21, Maven, Flyway 10, JUnit 5 against a `pgvector/pgvector:pg15` container, plain JDBC (`java.sql`), PostgreSQL 15 + `pgvector` + `pgcrypto`.

**Environment note (ruling, see ledger):** the plan originally specified Testcontainers to manage the `pgvector/pgvector:pg15` container per test run. On this machine, Testcontainers' Docker-API client (docker-java) cannot reach the Docker Desktop daemon (it gets an empty/malformed `/info` response) even though the daemon is healthy and reachable over plain JDBC/HTTP — a verified, reproducible environment issue, not a code defect. `AbstractIntegrationTest` (Task 1) instead connects to a long-lived container started once via `docker run` (`docker run -d --name rw-test-postgres -p 55432:5432 -e POSTGRES_DB=rw_test -e POSTGRES_USER=test -e POSTGRES_PASSWORD=test pgvector/pgvector:pg15`), and Flyway's `clean()` + `migrate()` in `@BeforeAll` reproduce the fresh-schema isolation a new Testcontainers instance would have given. No task after Task 1 needs to change: every later task only calls `newConnection()` / `newAppUserConnection(String)`, whose signatures are unchanged.

**Spec:** [`../../../ARCHITECTURE.md`](../../../ARCHITECTURE.md) (sections 3–4), [`../../../DECISIONS.md`](../../../DECISIONS.md), [`../../er-diagram.md`](../../er-diagram.md), [`../../../contexto.md`](../../../contexto.md) (requirements 1–3, 9).

## Global Constraints

- Database name: `bd_carlos_restrepo_hamilton` (already created on Supabase — verified working via the session pooler).
- All table/column names in English, prefixed `rw_`.
- `timestamptz`, UTC, for every date/time column.
- FKs must have an explicit, justified `ON DELETE`.
- At least one partial unique index (this plan creates two).
- No physical `DELETE` of messages — soft delete only (`deleted_at`).
- RLS on `rw_channels` and `rw_messages`, application role `app_user` created **without** `BYPASSRLS`.
- Actor propagated per-transaction via `app.current_user_id` (`set_config(..., true)`).
- No string-concatenated SQL, no `OFFSET` pagination anywhere.
- Never commit a real secret. The `app_user` role password is a Flyway placeholder (`${app_user_password}`), supplied via environment, never hardcoded in a migration file.

---

### Task 1: Backend project scaffold, Flyway + Testcontainers wiring

**Files:**
- Create: `backend/pom.xml`
- Create: `backend/src/main/resources/application.yml`
- Create: `backend/src/test/java/com/riwi/messaging/AbstractIntegrationTest.java`
- Create: `.gitignore`
- Create: `.env.example`

**Interfaces:**
- Produces: `AbstractIntegrationTest` (package `com.riwi.messaging`) — every later DB test extends this. Exposes `protected Connection newConnection()` (raw `postgres` superuser connection) and `protected Connection newAppUserConnection(String actingUserId)` (connects as `app_user`, sets `app.current_user_id` transaction-local via a parameterized `set_config` call, `autoCommit=false`). Migrations are applied once in a static `@BeforeAll` against the shared Testcontainers instance using Flyway's Java API, with `app_user_password` placeholder set to `"test_app_user_password"`.

- [ ] **Step 1: Initialize git and the repo skeleton**

```bash
git init
mkdir -p backend/src/main/resources/db/migration backend/src/test/java/com/riwi/messaging/db
```

- [ ] **Step 2: Write `.gitignore`**

```gitignore
.env
target/
node_modules/
dist/
*.class
.idea/
*.iml
```

- [ ] **Step 3: Write `.env.example`**

```dotenv
# Supabase connection (session pooler, IPv4-compatible)
SPRING_DATASOURCE_URL=jdbc:postgresql://aws-0-us-west-2.pooler.supabase.com:5432/bd_carlos_restrepo_hamilton?sslmode=require
SPRING_DATASOURCE_USERNAME=postgres.odnvkayjjyreauiajhki
SPRING_DATASOURCE_PASSWORD=
# Password for the application role created by V4__rls.sql — set this to a value you choose,
# never the Supabase superuser password.
APP_USER_PASSWORD=
JWT_SECRET=
GEMINI_API_KEY=
```

- [ ] **Step 4: Write `backend/pom.xml`**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.4</version>
    <relativePath/>
  </parent>

  <groupId>com.riwi</groupId>
  <artifactId>messaging-backend</artifactId>
  <version>0.1.0</version>
  <packaging>jar</packaging>

  <properties>
    <java.version>21</java.version>
    <testcontainers.version>1.20.1</testcontainers.version>
  </properties>

  <dependencies>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-jdbc</artifactId>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-core</artifactId>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-postgresql</artifactId>
    </dependency>
    <dependency>
      <groupId>org.postgresql</groupId>
      <artifactId>postgresql</artifactId>
    </dependency>

    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <scope>test</scope>
    </dependency>
    <dependency>
      <groupId>org.testcontainers</groupId>
      <artifactId>junit-jupiter</artifactId>
      <version>${testcontainers.version}</version>
      <scope>test</scope>
    </dependency>
    <dependency>
      <groupId>org.testcontainers</groupId>
      <artifactId>postgresql</artifactId>
      <version>${testcontainers.version}</version>
      <scope>test</scope>
    </dependency>
  </dependencies>

  <dependencyManagement>
    <dependencies>
      <dependency>
        <groupId>org.testcontainers</groupId>
        <artifactId>testcontainers-bom</artifactId>
        <version>${testcontainers.version}</version>
        <type>pom</type>
        <scope>import</scope>
      </dependency>
    </dependencies>
  </dependencyManagement>

  <build>
    <plugins>
      <plugin>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-maven-plugin</artifactId>
      </plugin>
    </plugins>
  </build>
</project>
```

- [ ] **Step 5: Write `backend/src/main/resources/application.yml`**

```yaml
spring:
  application:
    name: messaging-backend
  datasource:
    url: ${SPRING_DATASOURCE_URL}
    username: ${SPRING_DATASOURCE_USERNAME}
    password: ${SPRING_DATASOURCE_PASSWORD}
  flyway:
    locations: classpath:db/migration
    placeholder-replacement: true
    placeholders:
      app_user_password: ${APP_USER_PASSWORD}
```

- [ ] **Step 6: Write `backend/src/test/java/com/riwi/messaging/AbstractIntegrationTest.java`**

```java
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
```

- [ ] **Step 7: Verify the module compiles and the base test class boots the container**

Run: `cd backend && ./mvnw -q compile`
Expected: `BUILD SUCCESS` (no migrations exist yet, so nothing runs against the container in this step — this only confirms the project compiles).

If `mvnw` is not present yet, generate the wrapper first: `mvn -N io.takari:maven:wrapper -Dmaven=3.9.9` (run once, from `backend/`).

- [ ] **Step 8: Commit**

```bash
git add .gitignore .env.example backend/pom.xml backend/src/main/resources/application.yml backend/src/test/java/com/riwi/messaging/AbstractIntegrationTest.java
git commit -m "chore: scaffold backend project with Flyway and Testcontainers wiring"
```

---

### Task 2: Core tables — users, channels, membership, messages, edit history, read status

**Files:**
- Create: `backend/src/main/resources/db/migration/V1__init_core_tables.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/CoreTablesTest.java`

**Interfaces:**
- Consumes: `AbstractIntegrationTest` (Task 1).
- Produces: tables `rw_users`, `rw_channels`, `rw_channel_members`, `rw_messages`, `rw_message_edit_history`, `rw_message_read_status`, extension `pgcrypto` (for `gen_random_uuid()`). Later tasks reference these table/column names verbatim.

- [ ] **Step 1: Write the failing test**

```java
package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoreTablesTest extends AbstractIntegrationTest {

    @Test
    void insertsUserChannelMembershipAndMessage() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "carlos@riwi.co");
            String channelId = insertChannel(conn, "general", "group");
            addMember(conn, channelId, userId, "admin");
            String messageId = insertMessage(conn, channelId, userId, "hello team");
            conn.commit();

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT status, deleted_at FROM rw_messages WHERE id = ?::uuid")) {
                ps.setString(1, messageId);
                ResultSet rs = ps.executeQuery();
                assertEquals(true, rs.next());
                assertEquals("sent", rs.getString("status"));
                assertEquals(null, rs.getTimestamp("deleted_at"));
            }
        }
    }

    @Test
    void emailUniqueOnlyAmongActiveUsers() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "dup@riwi.co");
            // A second insert with the same email must fail while the first is active.
            assertThrows(SQLException.class, () -> insertUser(conn, "dup@riwi.co"));
            conn.rollback();

            // Soft-delete the user, then the email becomes reusable.
            conn.setAutoCommit(false);
            String activeUserId = insertUser(conn, "dup2@riwi.co");
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE rw_users SET deleted_at = now() WHERE id = ?::uuid")) {
                ps.setString(1, activeUserId);
                ps.executeUpdate();
            }
            insertUser(conn, "dup2@riwi.co"); // must succeed now
            conn.commit();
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

    private String insertChannel(Connection conn, String name, String type) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channels (name, type) VALUES (?, ?) RETURNING id")) {
            ps.setString(1, name);
            ps.setString(2, type);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void addMember(Connection conn, String channelId, String userId, String role) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id, role) VALUES (?::uuid, ?::uuid, ?)")) {
            ps.setString(1, channelId);
            ps.setString(2, userId);
            ps.setString(3, role);
            ps.executeUpdate();
        }
    }

    private String insertMessage(Connection conn, String channelId, String senderId, String content) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content, status) VALUES (?::uuid, ?::uuid, ?, 'sent') RETURNING id")) {
            ps.setString(1, channelId);
            ps.setString(2, senderId);
            ps.setString(3, content);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=CoreTablesTest`
Expected: FAIL — `relation "rw_users" does not exist` (no migration yet).

- [ ] **Step 3: Write `V1__init_core_tables.sql`**

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE rw_users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    position VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ
);

-- Partial unique index: an email must be unique only among active (non-deleted)
-- users, so it can be reused after a soft-delete without a schema change.
CREATE UNIQUE INDEX rw_users_email_active_unique ON rw_users (email) WHERE deleted_at IS NULL;

CREATE TABLE rw_channels (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    type VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT rw_channels_type_check CHECK (type IN ('direct', 'group'))
);

CREATE TABLE rw_channel_members (
    channel_id UUID NOT NULL REFERENCES rw_channels(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL DEFAULT 'member',
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (channel_id, user_id),
    CONSTRAINT rw_channel_members_role_check CHECK (role IN ('member', 'admin'))
);

CREATE TABLE rw_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id UUID NOT NULL REFERENCES rw_channels(id) ON DELETE RESTRICT,
    sender_id UUID NOT NULL REFERENCES rw_users(id) ON DELETE RESTRICT,
    content TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'sent',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ,
    CONSTRAINT rw_messages_status_check CHECK (status IN ('pending', 'sent', 'failed'))
);

-- ON DELETE RESTRICT on channel_id/sender_id: a channel or user must be explicitly
-- handled (soft-deleted) before removal — messages are never silently orphaned or
-- cascaded away, since physical message deletion is forbidden by requirement 4.
CREATE INDEX rw_messages_channel_created_idx
    ON rw_messages (channel_id, created_at DESC, id DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE rw_message_edit_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id UUID NOT NULL REFERENCES rw_messages(id) ON DELETE CASCADE,
    previous_content TEXT NOT NULL,
    edited_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE rw_message_read_status (
    message_id UUID NOT NULL REFERENCES rw_messages(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    read_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, user_id)
);
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=CoreTablesTest`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V1__init_core_tables.sql backend/src/test/java/com/riwi/messaging/db/CoreTablesTest.java
git commit -m "feat(db): core tables for users, channels, membership, messages"
```

---

### Task 3: pgvector embeddings table + search-vector consistency trigger

**Files:**
- Create: `backend/src/main/resources/db/migration/V2__pgvector_embeddings.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/VectorEmbeddingsTest.java`

**Interfaces:**
- Consumes: `rw_messages` (Task 2).
- Produces: table `rw_message_embeddings(message_id PK/FK, embedding vector(768), content_tsvector tsvector, updated_at)`; trigger `rw_trg_messages_sync_search_vector` keeps `content_tsvector` in sync on insert/update of `rw_messages.content`. The `embedding` column (semantic vector) is populated later by the backend after calling Gemini's `embed()` — no external HTTP call can happen inside a SQL trigger, so this migration only guarantees the row exists and the lexical (`tsvector`) side stays consistent; a later backend task does `UPDATE rw_message_embeddings SET embedding = ? WHERE message_id = ?`.

- [ ] **Step 1: Write the failing test**

```java
package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VectorEmbeddingsTest extends AbstractIntegrationTest {

    @Test
    void triggerCreatesAndUpdatesSearchVectorOnMessageChanges() throws SQLException {
        try (Connection conn = newConnection()) {
            conn.setAutoCommit(false);
            String userId = insertUser(conn, "search@riwi.co");
            String channelId = insertChannel(conn, "general");
            addMember(conn, channelId, userId);
            String messageId = insertMessage(conn, channelId, userId, "revisar el despliegue de docker");
            conn.commit();

            assertTrue(tsvectorMatches(conn, messageId, "despliegue"));

            updateMessageContent(conn, messageId, "revisar el pipeline de integracion continua");
            conn.commit();

            assertTrue(tsvectorMatches(conn, messageId, "pipeline"));
            assertEquals(false, tsvectorMatches(conn, messageId, "despliegue"));
        }
    }

    private boolean tsvectorMatches(Connection conn, String messageId, String term) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT content_tsvector @@ plainto_tsquery('spanish', ?) AS matches " +
                "FROM rw_message_embeddings WHERE message_id = ?::uuid")) {
            ps.setString(1, term);
            ps.setString(2, messageId);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getBoolean("matches");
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

    private String insertMessage(Connection conn, String channelId, String senderId, String content) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content, status) VALUES (?::uuid, ?::uuid, ?, 'sent') RETURNING id")) {
            ps.setString(1, channelId);
            ps.setString(2, senderId);
            ps.setString(3, content);
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getString("id");
        }
    }

    private void updateMessageContent(Connection conn, String messageId, String newContent) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE rw_messages SET content = ?, updated_at = now() WHERE id = ?::uuid")) {
            ps.setString(1, newContent);
            ps.setString(2, messageId);
            ps.executeUpdate();
        }
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=VectorEmbeddingsTest`
Expected: FAIL — `relation "rw_message_embeddings" does not exist`.

- [ ] **Step 3: Write `V2__pgvector_embeddings.sql`**

```sql
CREATE EXTENSION IF NOT EXISTS vector;

-- 768 dimensions matches Gemini's text-embedding-004 output size.
CREATE TABLE rw_message_embeddings (
    message_id UUID PRIMARY KEY REFERENCES rw_messages(id) ON DELETE CASCADE,
    embedding vector(768),
    content_tsvector tsvector,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX rw_message_embeddings_tsv_idx ON rw_message_embeddings USING GIN (content_tsvector);
CREATE INDEX rw_message_embeddings_vec_idx ON rw_message_embeddings
    USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);

CREATE OR REPLACE FUNCTION rw_fn_sync_message_search_vector() RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO rw_message_embeddings (message_id, content_tsvector, updated_at)
    VALUES (NEW.id, to_tsvector('spanish', NEW.content), now())
    ON CONFLICT (message_id) DO UPDATE
        SET content_tsvector = to_tsvector('spanish', NEW.content),
            updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER rw_trg_messages_sync_search_vector
    AFTER INSERT OR UPDATE OF content ON rw_messages
    FOR EACH ROW
    EXECUTE FUNCTION rw_fn_sync_message_search_vector();
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=VectorEmbeddingsTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V2__pgvector_embeddings.sql backend/src/test/java/com/riwi/messaging/db/VectorEmbeddingsTest.java
git commit -m "feat(db): pgvector embeddings table with search-vector trigger"
```

---

### Task 4: Auth and copilot tables — refresh tokens, system prompts, copilot query log

**Files:**
- Create: `backend/src/main/resources/db/migration/V3__auth_and_copilot_tables.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/AuthCopilotTablesTest.java`

**Interfaces:**
- Consumes: `rw_users`, `rw_channels` (Task 2).
- Produces: `rw_refresh_tokens`, `rw_system_prompts` (with a partial unique index enforcing at most one active version), `rw_copilot_queries`.

- [ ] **Step 1: Write the failing test**

```java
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=AuthCopilotTablesTest`
Expected: FAIL — `relation "rw_system_prompts" does not exist`.

- [ ] **Step 3: Write `V3__auth_and_copilot_tables.sql`**

```sql
CREATE TABLE rw_refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    rotated_from_id UUID REFERENCES rw_refresh_tokens(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX rw_refresh_tokens_user_idx ON rw_refresh_tokens (user_id);
CREATE UNIQUE INDEX rw_refresh_tokens_hash_unique ON rw_refresh_tokens (token_hash);

CREATE TABLE rw_system_prompts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version INT NOT NULL,
    content TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT rw_system_prompts_version_unique UNIQUE (version)
);

-- Partial unique index over a constant expression: guarantees at most one
-- active system prompt at any time, without a separate lock/service.
CREATE UNIQUE INDEX rw_system_prompts_one_active ON rw_system_prompts ((true)) WHERE is_active;

CREATE TABLE rw_copilot_queries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES rw_users(id) ON DELETE CASCADE,
    channel_id UUID REFERENCES rw_channels(id) ON DELETE SET NULL,
    query TEXT NOT NULL,
    response TEXT NOT NULL,
    tokens_used INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX rw_copilot_queries_user_idx ON rw_copilot_queries (user_id, created_at DESC);
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=AuthCopilotTablesTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V3__auth_and_copilot_tables.sql backend/src/test/java/com/riwi/messaging/db/AuthCopilotTablesTest.java
git commit -m "feat(db): refresh tokens, versioned system prompts, copilot query log"
```

---

### Task 5: Row Level Security — `app_user` role and channel/message policies

**Files:**
- Create: `backend/src/main/resources/db/migration/V4__row_level_security.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/RowLevelSecurityTest.java`

**Interfaces:**
- Consumes: all tables from Tasks 2–4; `AbstractIntegrationTest.newAppUserConnection(actorId)` (Task 1).
- Produces: role `app_user` (LOGIN, `NOBYPASSRLS`), RLS enabled on `rw_channels` and `rw_messages` with membership-based policies. This is the exact mechanism requirement 9's first mandatory test exercises — this task's test **is** that required test.

- [ ] **Step 1: Write the failing test**

```java
package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=RowLevelSecurityTest`
Expected: FAIL — `role "app_user" does not exist` (thrown from `newAppUserConnection`).

- [ ] **Step 3: Write `V4__row_level_security.sql`**

```sql
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'app_user') THEN
        CREATE ROLE app_user LOGIN PASSWORD '${app_user_password}' NOBYPASSRLS;
    END IF;
END $$;

GRANT USAGE ON SCHEMA public TO app_user;
GRANT SELECT, INSERT, UPDATE ON
    rw_users, rw_channels, rw_channel_members, rw_messages,
    rw_message_edit_history, rw_message_read_status, rw_message_embeddings,
    rw_refresh_tokens, rw_copilot_queries
    TO app_user;
GRANT SELECT ON rw_system_prompts TO app_user;

ALTER TABLE rw_channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE rw_messages ENABLE ROW LEVEL SECURITY;

-- No WITH CHECK given: Postgres reuses USING for both read and write when a
-- policy has no FOR clause, so this also blocks inserting a message into
-- (or reading a channel from) a channel the actor is not a member of —
-- defense in depth alongside the explicit checks inside rw_fn_send_message.
CREATE POLICY rw_channels_by_membership ON rw_channels
    USING (id IN (
        SELECT channel_id FROM rw_channel_members
        WHERE user_id = current_setting('app.current_user_id', true)::uuid
    ));

CREATE POLICY rw_messages_by_membership ON rw_messages
    USING (channel_id IN (
        SELECT channel_id FROM rw_channel_members
        WHERE user_id = current_setting('app.current_user_id', true)::uuid
    ));
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=RowLevelSecurityTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V4__row_level_security.sql backend/src/test/java/com/riwi/messaging/db/RowLevelSecurityTest.java
git commit -m "feat(db): app_user role and RLS policies on channels and messages"
```

---

### Task 6: `rw_v_user_conversations` view

**Files:**
- Create: `backend/src/main/resources/db/migration/V5__conversations_view.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/ConversationsViewTest.java`

**Interfaces:**
- Consumes: `rw_channel_members`, `rw_channels`, `rw_messages`, `rw_message_read_status` (Task 2); `app_user` role and RLS context (Task 5).
- Produces: view `rw_v_user_conversations(user_id, channel_id, channel_name, channel_type, last_message_id, last_message_content, last_message_at, unread_count)`, explicitly filtered to the acting user — this is the second place (with Task 5) that must never leak another user's rows.

- [ ] **Step 1: Write the failing test**

```java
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=ConversationsViewTest`
Expected: FAIL — `relation "rw_v_user_conversations" does not exist`.

- [ ] **Step 3: Write `V5__conversations_view.sql`**

```sql
CREATE VIEW rw_v_user_conversations AS
SELECT
    cm.user_id,
    c.id AS channel_id,
    c.name AS channel_name,
    c.type AS channel_type,
    lm.id AS last_message_id,
    lm.content AS last_message_content,
    lm.created_at AS last_message_at,
    (
        SELECT count(*)
        FROM rw_messages m
        WHERE m.channel_id = c.id
          AND m.deleted_at IS NULL
          AND m.sender_id <> cm.user_id
          AND NOT EXISTS (
              SELECT 1 FROM rw_message_read_status rs
              WHERE rs.message_id = m.id AND rs.user_id = cm.user_id
          )
    ) AS unread_count
FROM rw_channel_members cm
JOIN rw_channels c ON c.id = cm.channel_id
LEFT JOIN LATERAL (
    SELECT id, content, created_at
    FROM rw_messages m2
    WHERE m2.channel_id = c.id AND m2.deleted_at IS NULL
    ORDER BY m2.created_at DESC, m2.id DESC
    LIMIT 1
) lm ON true
-- Explicit filter, not left implicit: rw_channel_members itself has no RLS,
-- so without this WHERE the view would return every member's row for a
-- channel the caller can merely see via rw_channels' RLS policy.
WHERE cm.user_id = current_setting('app.current_user_id', true)::uuid;

GRANT SELECT ON rw_v_user_conversations TO app_user;
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=ConversationsViewTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V5__conversations_view.sql backend/src/test/java/com/riwi/messaging/db/ConversationsViewTest.java
git commit -m "feat(db): per-user conversations view with unread counts"
```

---

### Task 7: Stored procedures — `rw_sp_get_users`, `rw_sp_edit_delete_user`

**Files:**
- Create: `backend/src/main/resources/db/migration/V6__stored_procedures.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/StoredProceduresTest.java`

**Interfaces:**
- Consumes: `rw_users` (Task 2).
- Produces: `PROCEDURE rw_sp_get_users(p_limit INT, p_cursor_created_at TIMESTAMPTZ, p_cursor_id UUID, INOUT p_result refcursor)` (keyset-paginated user listing via a `refcursor` OUT param — callers `CALL` it inside a transaction, then read the named cursor before committing); `PROCEDURE rw_sp_edit_delete_user(p_user_id UUID, p_actor_id UUID, p_new_full_name VARCHAR, p_new_position VARCHAR, p_delete BOOLEAN)` (self-service edit or soft-delete, permission enforced inside the procedure).

- [ ] **Step 1: Write the failing test**

```java
package com.riwi.messaging.db;

import com.riwi.messaging.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StoredProceduresTest extends AbstractIntegrationTest {

    @Test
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=StoredProceduresTest`
Expected: FAIL — `procedure rw_sp_get_users(...) does not exist`.

- [ ] **Step 3: Write `V6__stored_procedures.sql`**

```sql
CREATE OR REPLACE PROCEDURE rw_sp_get_users(
    IN p_limit INT,
    IN p_cursor_created_at TIMESTAMPTZ,
    IN p_cursor_id UUID,
    INOUT p_result refcursor DEFAULT 'rw_sp_get_users_cursor'
)
LANGUAGE plpgsql
AS $$
BEGIN
    OPEN p_result FOR
        SELECT id, email, full_name, position, created_at
        FROM rw_users
        WHERE deleted_at IS NULL
          AND (p_cursor_created_at IS NULL OR (created_at, id) < (p_cursor_created_at, p_cursor_id))
        ORDER BY created_at DESC, id DESC
        LIMIT p_limit;
END;
$$;

CREATE OR REPLACE PROCEDURE rw_sp_edit_delete_user(
    IN p_user_id UUID,
    IN p_actor_id UUID,
    IN p_new_full_name VARCHAR,
    IN p_new_position VARCHAR,
    IN p_delete BOOLEAN
)
LANGUAGE plpgsql
AS $$
BEGIN
    -- MVP scope: self-service only. Admin-on-behalf-of editing is out of
    -- scope for the assessment window; see DECISIONS.md MVP cuts if added later.
    IF p_actor_id <> p_user_id THEN
        RAISE EXCEPTION 'FORBIDDEN: actor % cannot modify user %', p_actor_id, p_user_id
            USING ERRCODE = '42501';
    END IF;

    IF p_delete THEN
        UPDATE rw_users SET deleted_at = now() WHERE id = p_user_id AND deleted_at IS NULL;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'NOT_FOUND: user % not found or already deleted', p_user_id
                USING ERRCODE = 'P0002';
        END IF;
    ELSE
        UPDATE rw_users
        SET full_name = COALESCE(p_new_full_name, full_name),
            position = COALESCE(p_new_position, position)
        WHERE id = p_user_id AND deleted_at IS NULL;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'NOT_FOUND: user % not found or deleted', p_user_id
                USING ERRCODE = 'P0002';
        END IF;
    END IF;
END;
$$;

GRANT EXECUTE ON PROCEDURE rw_sp_get_users(INT, TIMESTAMPTZ, UUID, refcursor) TO app_user;
GRANT EXECUTE ON PROCEDURE rw_sp_edit_delete_user(UUID, UUID, VARCHAR, VARCHAR, BOOLEAN) TO app_user;
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=StoredProceduresTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V6__stored_procedures.sql backend/src/test/java/com/riwi/messaging/db/StoredProceduresTest.java
git commit -m "feat(db): stored procedures for user listing and self-service edit/delete"
```

---

### Task 8: Transactional functions — send, edit, delete message

**Files:**
- Create: `backend/src/main/resources/db/migration/V7__transactional_functions.sql`
- Test: `backend/src/test/java/com/riwi/messaging/db/TransactionalFunctionsTest.java`

**Interfaces:**
- Consumes: `rw_messages`, `rw_channel_members`, `rw_message_edit_history` (Task 2).
- Produces: `FUNCTION rw_fn_send_message(p_channel_id UUID, p_sender_id UUID, p_content TEXT) RETURNS rw_messages`; `FUNCTION rw_fn_edit_message(p_message_id UUID, p_actor_id UUID, p_new_content TEXT) RETURNS rw_messages`; `FUNCTION rw_fn_delete_message(p_message_id UUID, p_actor_id UUID) RETURNS VOID`. These are what the backend's `SendMessageUseCase`/`EditMessageUseCase`/`DeleteMessageUseCase` (a later plan) call — never raw `INSERT`/`UPDATE` on `rw_messages` from application code.

- [ ] **Step 1: Write the failing test**

```java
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./mvnw -q test -Dtest=TransactionalFunctionsTest`
Expected: FAIL — `function rw_fn_send_message(...) does not exist`.

- [ ] **Step 3: Write `V7__transactional_functions.sql`**

```sql
CREATE OR REPLACE FUNCTION rw_fn_send_message(
    p_channel_id UUID,
    p_sender_id UUID,
    p_content TEXT
) RETURNS rw_messages
LANGUAGE plpgsql
AS $$
DECLARE
    v_message rw_messages;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM rw_channel_members
        WHERE channel_id = p_channel_id AND user_id = p_sender_id
    ) THEN
        RAISE EXCEPTION 'FORBIDDEN: user % is not a member of channel %', p_sender_id, p_channel_id
            USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_messages (channel_id, sender_id, content, status)
    VALUES (p_channel_id, p_sender_id, p_content, 'sent')
    RETURNING * INTO v_message;

    RETURN v_message;
END;
$$;

CREATE OR REPLACE FUNCTION rw_fn_edit_message(
    p_message_id UUID,
    p_actor_id UUID,
    p_new_content TEXT
) RETURNS rw_messages
LANGUAGE plpgsql
AS $$
DECLARE
    v_message rw_messages;
BEGIN
    SELECT * INTO v_message FROM rw_messages WHERE id = p_message_id AND deleted_at IS NULL FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'NOT_FOUND: message % not found or deleted', p_message_id USING ERRCODE = 'P0002';
    END IF;

    IF v_message.sender_id <> p_actor_id THEN
        RAISE EXCEPTION 'FORBIDDEN: user % cannot edit message %', p_actor_id, p_message_id USING ERRCODE = '42501';
    END IF;

    INSERT INTO rw_message_edit_history (message_id, previous_content)
    VALUES (p_message_id, v_message.content);

    UPDATE rw_messages
    SET content = p_new_content, updated_at = now()
    WHERE id = p_message_id
    RETURNING * INTO v_message;

    RETURN v_message;
END;
$$;

CREATE OR REPLACE FUNCTION rw_fn_delete_message(
    p_message_id UUID,
    p_actor_id UUID
) RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    v_sender_id UUID;
BEGIN
    SELECT sender_id INTO v_sender_id FROM rw_messages WHERE id = p_message_id AND deleted_at IS NULL FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'NOT_FOUND: message % not found or already deleted', p_message_id USING ERRCODE = 'P0002';
    END IF;

    IF v_sender_id <> p_actor_id THEN
        RAISE EXCEPTION 'FORBIDDEN: user % cannot delete message %', p_actor_id, p_message_id USING ERRCODE = '42501';
    END IF;

    UPDATE rw_messages SET deleted_at = now() WHERE id = p_message_id;
END;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_send_message(UUID, UUID, TEXT) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_edit_message(UUID, UUID, TEXT) TO app_user;
GRANT EXECUTE ON FUNCTION rw_fn_delete_message(UUID, UUID) TO app_user;
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./mvnw -q test -Dtest=TransactionalFunctionsTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V7__transactional_functions.sql backend/src/test/java/com/riwi/messaging/db/TransactionalFunctionsTest.java
git commit -m "feat(db): transactional functions for sending, editing, deleting messages"
```

---

### Task 9: `seed.json` corpus

**Files:**
- Create: `seed.json`

**Interfaces:**
- Produces: the corpus deliverable required by requirement 1. A later backend task (outside this plan) implements the loader that reads this file and calls `rw_fn_send_message` / direct inserts for users and channels — never raw bulk `INSERT` bypassing the functions, so seeding respects the same rules as normal usage.

- [ ] **Step 1: Write `seed.json`**

```json
{
  "entities": [
    {
      "name": "rw_users",
      "description": "Riwi employees who can authenticate and exchange messages.",
      "normalization_notes": "1NF: no multivalued columns. 3NF: 'position' depends only on the user id, not on any other non-key column."
    },
    {
      "name": "rw_channels",
      "description": "Direct or group conversations.",
      "normalization_notes": "type is constrained to direct|group via CHECK, not a separate lookup table (YAGNI at this scale)."
    },
    {
      "name": "rw_channel_members",
      "description": "Join entity between users and channels; carries a per-channel role.",
      "normalization_notes": "2NF: role and joined_at depend on the full (channel_id, user_id) pair, not on either column alone."
    },
    {
      "name": "rw_messages",
      "description": "Messages sent in a channel; soft-deleted, never physically removed.",
      "normalization_notes": "status and deleted_at depend only on the message id; channel_name/sender_email are deliberately NOT stored here (would be a transitive dependency)."
    }
  ],
  "relationships": [
    { "from": "rw_users", "to": "rw_channel_members", "type": "one-to-many", "rule": "a user can be a member of many channels" },
    { "from": "rw_channels", "to": "rw_channel_members", "type": "one-to-many", "rule": "a channel has many members" },
    { "from": "rw_channels", "to": "rw_messages", "type": "one-to-many", "rule": "a channel contains many messages" },
    { "from": "rw_users", "to": "rw_messages", "type": "one-to-many", "rule": "a user sends many messages" }
  ],
  "business_rules": [
    "A user can only read messages in channels they are a member of (enforced by RLS, not just application code).",
    "A message can never be physically deleted — only soft-deleted via deleted_at.",
    "Editing a message preserves the previous content in rw_message_edit_history before overwriting it.",
    "Only one rw_system_prompts row may be is_active at a time.",
    "An email is unique only among non-deleted users, so it can be reused after account deletion."
  ],
  "seed_data": {
    "users": [
      { "email": "carlos.restrepo@riwi.co", "full_name": "Carlos Restrepo", "position": "Software Engineer" },
      { "email": "ana.gomez@riwi.co", "full_name": "Ana Gomez", "position": "Product Manager" },
      { "email": "luis.perez@riwi.co", "full_name": "Luis Perez", "position": "QA Analyst" }
    ],
    "channels": [
      { "name": "general", "type": "group", "members": ["carlos.restrepo@riwi.co", "ana.gomez@riwi.co", "luis.perez@riwi.co"] },
      { "name": "carlos-ana-dm", "type": "direct", "members": ["carlos.restrepo@riwi.co", "ana.gomez@riwi.co"] }
    ],
    "messages": [
      { "channel": "general", "sender": "carlos.restrepo@riwi.co", "content": "Bienvenidos al canal general del equipo." },
      { "channel": "general", "sender": "ana.gomez@riwi.co", "content": "Gracias Carlos, aqui coordinamos las entregas." },
      { "channel": "carlos-ana-dm", "sender": "ana.gomez@riwi.co", "content": "Podemos revisar el avance del backend hoy?" }
    ]
  }
}
```

- [ ] **Step 2: Commit**

```bash
git add seed.json
git commit -m "docs: add seed.json corpus with entities, relationships, and business rules"
```

---

## After this plan

This plan produces a fully tested database layer running against both Testcontainers and the real Supabase instance. The next plan (separate sub-project) builds the Spring Boot Clean Architecture layers (domain/application/infrastructure/interfaces), JWT auth, and the REST/WebSocket API on top of these tables, functions, and procedures — using the exact names and signatures listed in each task's "Produces" line above.

**Token-saving workflow while executing:** after each task's commit, run `graphify update .` (per the project's `CLAUDE.md`) so the graph reflects the new SQL/Java files. When a later task needs to recall a signature or table shape from an earlier task, prefer `graphify query "<question>"` or `graphify explain "<name>"` over re-reading full files.
