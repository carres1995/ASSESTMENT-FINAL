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

**Channel membership management (invite/add a member) is not built.** `app_user` has only `SELECT` on `rw_channel_members` — no `INSERT`/`UPDATE`. A code-review of the RLS migration correctly caught that granting `INSERT` there (as the original plan did) let any `app_user` connection insert itself into any channel's membership, which fully defeats the RLS policies on `rw_channels`/`rw_messages` (they trust `rw_channel_members`). Adding members is deferred to a `SECURITY DEFINER` function in the backend/API work, so the permission check ("is the actor an admin of this channel?") lives in PostgreSQL rather than being reachable via a raw grant.

**`rw_users` and `rw_refresh_tokens` have no Row Level Security — and this is worse than "read exposure."** Requirement 3 scopes RLS to "canales y mensajes" only, so this isn't a spec gap. But `app_user` holds not just `SELECT`, **also `INSERT`/`UPDATE`**, on both tables with no column restriction: any `app_user` connection can `SELECT` every user's `password_hash` and every refresh token hash, **and** can `UPDATE` any user's `password_hash` directly (account takeover) or soft-delete any account, and can insert/rotate refresh tokens for a user it isn't acting as. The correct fix is a narrow `SECURITY DEFINER` function for the one legitimate cross-user case (looking up a user by email during login, before any actor/JWT context exists), combined with revoking direct write access so all writes go through validated procedures/functions — left for the auth-flow task, flagged here at its real severity (caught and downgraded from "read-only exposure" by the final whole-branch review's triage) so it isn't underscoped when that task starts.

**Messages can be written directly by `app_user`, bypassing `rw_fn_send_message`/`rw_fn_edit_message`/`rw_fn_delete_message` entirely.** `app_user` has direct `INSERT`/`UPDATE` on `rw_messages`. RLS constrains which *channel* a row may belong to, but nothing constrains `sender_id` or requires going through the functions — a connection could insert a message with someone else's `sender_id` (impersonation) or edit another member's message content directly, leaving no `rw_message_edit_history` row and defeating the "preserve original state" business rule. The functions also trust a caller-supplied `p_actor_id` parameter rather than cross-checking it against the `app.current_user_id` session GUC that RLS relies on, so even a caller going through the functions could pass a mismatched actor. **Deferred as the first task of the next (backend/API) plan**, not fixed in this DB-foundation plan, because the correct fix — converting the three functions (plus `rw_sp_edit_delete_user`) to `SECURITY DEFINER` with `FORCE ROW LEVEL SECURITY`, revoking direct table writes from `app_user`, and adding the actor/GUC cross-check — requires rewriting every existing test that calls these routines to go through an authenticated `app_user` connection with the GUC set, which only makes sense once the JWT/actor-propagation design from the auth-flow task exists to test against realistically. Not reachable through the intended REST API (the backend never lets a client set `sender_id` or `p_actor_id` directly), so this is defense-in-depth exposure requiring the `app_user` DB credential, not a live end-user hole — but it means the database is not yet the sole enforcement boundary requirement 3 asks for, and must be closed before the backend ships.
