# Decisions

Technical decision log for the assessment. Each entry: the decision, why it was made, and what it costs.

## Backend: Java 21 + Spring Boot 3, Clean Architecture

**Why:** Spring Boot gives production-grade JWT/security, WebSocket/STOMP, and validation out of the box, and the team's own preference is Java/Spring. Clean Architecture is applied explicitly (not left implicit) so the domain has zero dependency on Spring or the JDBC driver — the requirement asks for this to be demonstrable, not just true by accident.

**Cost:** more boilerplate (explicit ports/adapters) than a framework-driven CRUD app; accepted because it's exactly what the rubric evaluates.

## Data access: Spring JdbcClient, not JPA/Hibernate

**Why:** the assessment requires the critical logic to live in PostgreSQL (functions, procedures, RLS) and requires `app.current_user_id` to be set per transaction before any query runs. An ORM fights both: it hides the raw SQL needed to invoke stored functions/procedures cleanly, and its session/transaction lifecycle makes per-transaction `SET LOCAL` easy to get wrong. JdbcClient gives direct control over both, plus straightforward keyset-pagination queries.

**Cost:** manual row mapping instead of automatic entity mapping — acceptable at this scale (a handful of aggregates).

## Frontend: React + TypeScript

**Why:** best ecosystem fit for the three required capabilities together — WebSocket-driven real-time UI, `react-i18next` for the es/en requirement, and independent composition of the three UI zones as separate feature folders.

## Database: PostgreSQL 15+ on Supabase, not a Docker container

**Why:** requested by the coder to simplify local setup and get managed backups/observability for free; Supabase is PostgreSQL under the hood, so every requirement (RLS, functions, procedures, triggers, `pgvector`) works unmodified. `docker compose up` therefore only starts `backend` and `frontend`.

**Cost / risk accepted:** the project now depends on network access to Supabase during development and grading, instead of a fully offline `docker compose up`. Connection credentials must be supplied via `.env` (see [Supabase database naming](#supabase-database-naming) below on why this doesn't weaken the "clean machine, README only" requirement).

### Supabase database naming

Requirement 2 mandates the physical database be named `bd_nombre_apellido_clan`. Supabase hosted projects default to a fixed `postgres` database, which looked like a hard platform limitation. **Verified directly against the project's pooler connection** (`aws-0-us-west-2.pooler.supabase.com:5432`, role `postgres.odnvkayjjyreauiajhki`, which carries `rolcreatedb = true`):

```sql
CREATE DATABASE bd_carlos_restrepo_hamilton;
```

succeeded, and the Supavisor pooler proxies connections to it directly via `dbname=bd_carlos_restrepo_hamilton` in the connection string — no separate direct-connection endpoint was needed. `pgvector` (`CREATE EXTENSION vector;`, v0.8.2) was enabled on that database, not on `postgres`. No fallback (schema-as-database-name) was required.

**Operational note:** the database password was shared in plaintext during the working session and must be rotated (Supabase dashboard → Project Settings → Database → Reset database password) before submission; the new value goes only into a local, gitignored `.env`, never into a tracked file.

## Vector store: `pgvector` inside PostgreSQL, not an external vector DB

**Why:** keeps embeddings in the same transactional, RLS-protected database as the messages they belong to. The consistency trigger required by requirement 4 (embeddings must stay in sync with message content) is a single `AFTER INSERT OR UPDATE` trigger instead of a dual-write/sync problem between two systems. One engine to operate instead of two.

**Cost:** less specialized ANN performance than a dedicated vector database at very large scale — irrelevant at this project's scale, and can be revisited later without changing the domain layer (the port `EmbeddingPort`/`MessageRepository` hides the storage choice).

## AI provider: Gemini, behind an OpenAI-SDK-shaped port

**Why:** requirement 8 requires the AI provider be interchangeable behind "a specific interface such as the OpenAI SDK." `AiProviderPort` is modeled on that shape (`embed`, `complete` with a chat-messages-like payload); `GeminiAdapter` is the only implementation today. Swapping to OpenAI, Anthropic, or another provider later means adding one adapter class, not touching any use case — the Strategy pattern is the direct answer to this requirement, not decoration.

## Migrations: Flyway

**Why:** versioned, ordered SQL migrations (`V1__init.sql`, `V2__rls.sql`, ...) that run automatically on backend startup and can also be invoked explicitly (`./mvnw flyway:migrate`) — satisfies the "documented command to run migrations" deliverable and keeps the DDL as the single source of truth for schema history, reviewable in the same repo as the code that depends on it.

## Real-time transport: WebSocket + STOMP

**Why:** first-class Spring support, natural topic-per-channel model (`/topic/channel/{id}`), and the same JWT used for REST authenticates the STOMP `CONNECT` frame — one auth mechanism for both transports, not two.

## Auth: short-lived JWT + rotating opaque refresh token

**Why:** short access-token lifetime limits the blast radius of a leaked token; refresh rotation (each use invalidates the token and issues a new one, linked to its predecessor) lets reuse of a stolen refresh token be detected, not just tolerated. Refresh tokens are stored hashed, mirroring the password-hashing requirement — a database leak should not hand out usable tokens either.

## Pagination: keyset only, never `OFFSET`

**Why:** required explicitly (requirement 4), and it's the correct choice regardless — `OFFSET` pagination degrades linearly with page depth and produces duplicate/skipped rows under concurrent inserts, which a live chat has constantly.

## Message deletion: soft delete + edit history, never physical delete

**Why:** required explicitly (requirement 4) and matches the business rule in the project description ("messages must be deletable or editable while preserving their original state in case of failure"). `deleted_at` and `rw_message_edit_history` give an audit trail without ever running `DELETE FROM rw_messages`.

## Testing: JUnit 5 against real PostgreSQL

**Why:** the two required security tests (non-member rejected, private-channel content never leaked to the copilot) are only meaningful if RLS itself is exercised — mocking the database would test the mock, not the policy. Tests run against a real `pgvector/pgvector:pg15` instance, never a mock.

### Testing: a manually-started container, not Testcontainers

Originally planned as Testcontainers-managed (a fresh container per test run, no manual setup). On the development machine used for this assessment, Testcontainers' Docker-API client (docker-java) could not reach the Docker Desktop daemon — every connection strategy (default named pipe, the Docker Desktop Linux-engine pipe, and `tcp://localhost:2375` after enabling it in Docker Desktop settings) returned an empty/malformed `/info` response. This was verified as environment-specific, not a code or daemon problem: a plain `java.net.http.HttpClient` request against the exact same `tcp://localhost:2375/info` endpoint returned a full, real response.

**Cost accepted:** `./mvnw test` now requires the test container to already be running (`docker run -d --name rw-test-postgres -p 55432:5432 ... pgvector/pgvector:pg15`, documented in README.md), instead of Testcontainers starting and tearing it down automatically. Each test class calls Flyway's `clean()` then `migrate()` in `@BeforeAll` to reproduce the same fresh-schema isolation a new Testcontainers instance would give. If a grading environment doesn't hit this Docker Desktop issue, `AbstractIntegrationTest` can revert to the original Testcontainers-managed design with no changes to any other test file — every task after the database scaffold only calls `newConnection()` / `newAppUserConnection(String)`, which kept the same signatures.

## MVP scope and cuts

**Channel membership management, the `rw_users`/`rw_refresh_tokens` exposure, and the `rw_messages` direct-write bypass — all three closed in `V9__revoke_direct_writes.sql`.** The three gaps below were deferred by design until the backend/auth-flow task existed to test against; that task is now done, so all three are fixed the way this section originally promised: narrow `SECURITY DEFINER` functions for the one legitimate operation, plus revoking the direct grant that let a raw `app_user` connection bypass it.

- Channel membership: `rw_fn_add_channel_member` (admin-only, actor/GUC cross-checked) backs a new `POST /api/v1/channels/{channelId}/members` endpoint. No direct `INSERT` grant was added to `rw_channel_members` — the original concern (a raw grant would defeat the RLS policies that trust that table) stands, so the check lives in the function.
- `rw_users`/`rw_refresh_tokens`: `app_user` now has **zero** direct privileges on either table. `rw_fn_login_lookup`, `rw_fn_save_refresh_token`, `rw_fn_find_usable_refresh_token`, and `rw_fn_revoke_refresh_token` cover the two legitimate pre-authentication cases (login, refresh rotation) where no `app.current_user_id` GUC exists yet. `rw_sp_get_users`/`rw_sp_edit_delete_user` moved to `SECURITY DEFINER` to keep working after the grant revocation; `rw_sp_edit_delete_user` also gained the actor/GUC cross-check since (unlike login/refresh) it runs in an authenticated context.
- `rw_messages`: `FORCE ROW LEVEL SECURITY` + `REVOKE INSERT, UPDATE ... FROM app_user`. `rw_fn_send_message`/`rw_fn_edit_message`/`rw_fn_delete_message` are now `SECURITY DEFINER` and cross-check their actor parameter against `current_setting('app.current_user_id')` before doing anything, closing the impersonation gap the original functions left open (a caller could previously pass any `p_actor_id`/`p_sender_id`). `SELECT` stays granted — RLS from V4 still filters reads by membership.

A previously-unnoticed gap surfaced while wiring the membership endpoint's authorization test: **no global exception handler existed**, despite `README.md`/`ARCHITECTURE.md` describing "manejo uniforme de errores" and an `X-Correlation-Id` header as already implemented. Added `GlobalExceptionHandler` (`@RestControllerAdvice`, maps SQLSTATE `42501`→403 and `P0002`→404 from the `RAISE EXCEPTION` calls above) and `CorrelationIdFilter` (echoes or generates `X-Correlation-Id` on every response) to actually close requirement 5's ask, not just describe it.

**Vector RAG wiring (requirement 4/8).** `rw_message_embeddings.embedding vector(768)` existed with its IVFFlat index but nothing wrote or queried it — the copilot used `content_tsvector @@ plainto_tsquery` (fulltext) only. `AiProviderPort` gained `embed(String)`; `GeminiAiProvider` calls `text-embedding-004`; `LocalAiProvider` (the no-API-key dev fallback) uses a deterministic hashed bag-of-words vector so cosine similarity still reflects real word overlap without a network call. `MessageUseCase.send`/`edit` now re-embed synchronously right after the DB function call, which is what actually keeps V8's `embedding = NULL` staleness marker from going stale in practice. `JdbcCopilotRepository.retrieve()` now orders by `embedding <=> query_embedding` with a `0.85` max-cosine-distance floor (without it, `ORDER BY ... LIMIT` always returns the top-N rows regardless of relevance, breaking the "honest negative" requirement for unrelated questions). `/messages/search` (Q2) is untouched — it's still fulltext by design, only copilot retrieval moved to vector.
