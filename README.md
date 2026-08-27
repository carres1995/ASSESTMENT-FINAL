# RIWI Messaging Platform

Internal messaging platform for Riwi Co. S.A.S. — real-time channels, message search, and an AI copilot with Retrieval-Augmented Generation (RAG) that only ever answers from content the requesting user is authorized to see.

Built for the Employability Assessment — Cohort 6 (Clan Hamilton).

## Tech stack

| Layer | Choice |
|---|---|
| Database | PostgreSQL 15+ (hosted on Supabase) + `pgvector` |
| Migrations | Flyway |
| Backend | Java 21 + Spring Boot 3 (Clean Architecture, Spring JdbcClient — no JPA) |
| Real-time | WebSocket + STOMP |
| Auth | JWT (short-lived access token) + rotating refresh token |
| Frontend | React 18 + TypeScript, react-i18next (es/en) |
| AI copilot | Gemini, behind an OpenAI-SDK-shaped `AiProviderPort` (swappable) |
| Testing | JUnit 5 against a real PostgreSQL + pgvector container (not mocked; started manually, not via Testcontainers — see DECISIONS.md) |
| Deployment | Docker Compose (backend + frontend); database is managed on Supabase |

See [`ARCHITECTURE.md`](./ARCHITECTURE.md) for the system design and [`DECISIONS.md`](./DECISIONS.md) for the justification behind each choice and any MVP scope cuts.

## Prerequisites

- Docker + Docker Compose
- A Supabase project (PostgreSQL 15+, `pgvector` extension enabled) — see [Database setup](#database-setup)
- A Gemini API key
- Java 21 and Node.js 20+ (only needed for local development outside Docker)

## Database setup

The database is **not** part of `docker compose up` — it runs on Supabase.

1. Create a Supabase project named `bd-carlos-restrepo-hamilton`.
2. Connect with a direct (non-pooler) connection string as the `postgres` superuser and create the database required by the assessment naming convention:
   ```sql
   CREATE DATABASE bd_carlos_restrepo_hamilton;
   ```
   If your Supabase plan does not allow creating additional databases, use the fallback documented in [`DECISIONS.md`](./DECISIONS.md#supabase-database-naming) (a dedicated schema of the same name inside `postgres`).
3. Enable the `pgvector` extension on that database:
   ```sql
   CREATE EXTENSION IF NOT EXISTS vector;
   ```
4. Copy `.env.example` to `.env` and fill in your Supabase connection string and Gemini API key.

## Running the project

```bash
cp .env.example .env   # fill in real values — never commit .env
docker compose up
```

This starts the `backend` (Spring Boot) and `frontend` (React, served via nginx) containers. On startup, the backend runs Flyway migrations automatically against the configured Supabase database.

To run migrations manually:

```bash
docker compose exec backend ./mvnw flyway:migrate
```

To load the full corpus (`seed.json`) once the schema exists:

```bash
docker compose run --rm backend java -jar app.jar --seed
```

(`docker compose exec ... ./mvnw spring-boot:run` does not work here — the runtime image only ships the built jar, not Maven or the source tree. `docker compose run` starts a separate, unpublished one-shot container instead of reaching into the already-running `backend` service, so it doesn't conflict with its port.)

The seed loader calls the same database functions/procedures the API uses — it never inserts rows directly — so referential and business rules are enforced identically to normal usage. It is idempotent: users are matched by email and channels by name, so re-running `--seed` after a partial or repeat run only creates what's still missing.

Every seeded user (`carlos.restrepo@riwi.co`, `ana.gomez@riwi.co`, `luis.perez@riwi.co`) gets the same login password: **`Riwi123!`** (override via `APP_SEED_DEFAULT_PASSWORD` before seeding, e.g. for a production-like environment). Log into the frontend with any of those emails and that password.

## Running tests

Start the test database once (a real `pgvector/pgvector:pg15` container — not a mock):

```bash
docker run -d --name rw-test-postgres -p 55432:5432 -e POSTGRES_DB=rw_test -e POSTGRES_USER=test -e POSTGRES_PASSWORD=test pgvector/pgvector:pg15
```

Then run the suite:

```bash
cd backend && ./mvnw test
```

Each test class resets and re-migrates the schema (Flyway `clean()` + `migrate()`) before running, so tests don't see each other's data. See [`DECISIONS.md`](./DECISIONS.md#testing-a-manually-started-container-not-testcontainers) for why this container is started manually instead of via Testcontainers. Override `TEST_DB_JDBC_URL`/`TEST_DB_USERNAME`/`TEST_DB_PASSWORD` if your container uses different coordinates. At minimum:

- a test asserting a non-member of a channel is rejected when reading its messages (RLS enforcement)
- a test asserting the copilot never returns messages from private channels the requester does not belong to

## API documentation

Once the backend is running, interactive API docs are available via Swagger UI at `/swagger-ui.html` (OpenAPI spec at `/v3/api-docs`). A Postman collection export is also included in `docs/postman/`.

## Internationalization

The frontend ships in Spanish and English (`react-i18next`); no user-facing string is hardcoded in a component — all copy lives in `frontend/src/i18n/{es,en}.json`.

## Project structure

```
backend/    Spring Boot API — Clean Architecture (domain / application / infrastructure / interfaces)
            Flyway migrations (SQL functions/procedures/views/policies) live under
            backend/src/main/resources/db/migration/
frontend/   React + TypeScript SPA
docs/       ER diagram, Postman collection, execution evidence
seed.json   Full corpus, loaded via `--seed` (see "Running the project" above) — top-level, not under backend/ or a db/ folder
```

## Evidence

A demo video (≤5 minutes) covering login, sending a message, search, a copilot answer with citations, and a correct denial for an out-of-permission question is included at `docs/evidence/`.
