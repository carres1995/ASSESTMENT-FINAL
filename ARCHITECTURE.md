# Architecture

## 1. Overview

The system is a real-time internal messaging platform with an AI copilot. Three deployable units:

```mermaid
flowchart LR
    subgraph Client
        FE[React SPA]
    end
    subgraph "Docker Compose"
        BE[Spring Boot API<br/>REST + WebSocket/STOMP]
    end
    subgraph Supabase
        PG[(PostgreSQL 15+<br/>pgvector)]
    end
    GEMINI[Gemini API]

    FE -- "REST (JWT)" --> BE
    FE -- "WebSocket/STOMP (JWT)" --> BE
    BE -- "JdbcClient, app.current_user_id set per tx" --> PG
    BE -- "AiProviderPort" --> GEMINI
```

The database is not containerized — it is a managed Supabase PostgreSQL instance (`bd_carlos_restrepo_hamilton`), so `docker compose up` only starts `backend` and `frontend`.

## 2. Backend: Clean Architecture

```
backend/src/main/java/com/riwi/messaging/
  domain/            entities, value objects, ports (interfaces) — no framework, no JDBC
  application/        use cases: validate input -> call a port -> map result
  infrastructure/     adapters: JdbcClient repositories, GeminiAdapter, JwtProvider, WebSocket config
  interfaces/          REST controllers, WebSocket handlers, DTOs, exception mapping
```

**Dependency rule:** `interfaces` and `infrastructure` depend on `application`/`domain`; `domain` depends on nothing. A use case like `SendMessageUseCase` talks only to `MessageRepository` (a `domain` port) — it does not know whether that port is implemented with JdbcClient against PostgreSQL or an in-memory fake in a test.

**SOLID in practice:**
- **SRP** — each use case does one thing (`SendMessageUseCase`, `SearchMessagesUseCase`, `AskCopilotUseCase` are separate classes, not one "MessageService" god class).
- **OCP/DIP** — `AiProviderPort` lets the AI vendor change (Gemini today) without touching any use case; new adapters implement the port, nothing else changes.
- **ISP** — narrow ports (`MessageRepository`, `ChannelRepository`, `EmbeddingPort`) instead of one broad `DataAccess` interface.

**Design pattern — Strategy/Adapter for the AI provider:** `AiProviderPort` declares `embed(text)` and `complete(systemPrompt, context, query)` in a shape modeled on the OpenAI SDK's chat/embeddings contract. `GeminiAdapter` implements it today; swapping providers means adding a new adapter class and changing one Spring bean — zero changes in `application`. Justified because requirement 8 explicitly demands an interchangeable AI provider.

## 3. Data model

See the ER diagram and 3FN justification in [`docs/er-diagram.md`](./docs/er-diagram.md) (also exported as PDF for the deliverable). Summary of tables (all prefixed `rw_`, English names, `timestamptz` UTC):

| Table | Purpose |
|---|---|
| `rw_users` | accounts, hashed password, name, position |
| `rw_channels` | direct or group channels |
| `rw_channel_members` | membership + per-channel role — the basis for every RLS policy |
| `rw_messages` | message content and status (`pending/sent/failed`); `deleted_at` for soft delete — physical deletion is forbidden |
| `rw_message_edit_history` | previous content preserved on every edit |
| `rw_message_read_status` | per-user read receipts |
| `rw_message_embeddings` | pgvector embedding + tsvector per message, kept in sync by trigger |
| `rw_refresh_tokens` | hashed refresh tokens with rotation chain (`rotated_from_id`) |
| `rw_copilot_queries` | one row per copilot call, with token usage (feeds Query 4) |
| `rw_system_prompts` | versioned system prompts, one `is_active` at a time |

## 4. Business logic in the database

- **Transactional functions**: permission checks happen inside PostgreSQL functions (`SECURITY INVOKER`, relying on RLS), so a failed step leaves no partial state — the function's own transaction rolls back atomically.
- **Row Level Security**: enabled on `rw_channels` and `rw_messages`. The application connects as `app_user`, a role created **without `BYPASSRLS`**. Every request sets `SELECT set_config('app.current_user_id', :userId, true)` at the start of its transaction; policies reference that setting, e.g.:
  ```sql
  CREATE POLICY messages_by_membership ON rw_messages
    USING (channel_id IN (
      SELECT channel_id FROM rw_channel_members
      WHERE user_id = current_setting('app.current_user_id')::uuid
    ));
  ```
  This means even a bug in the Java layer cannot leak cross-channel data — the database enforces it independently.
- **View**: `rw_v_user_conversations` — one row per channel the current user belongs to, with last message preview and unread count. It is protected by its own explicit `WHERE cm.user_id = current_setting('app.current_user_id', true)::uuid` filter (`rw_channel_members`, the table that filter reads, has no RLS policy of its own), and — as of the security-hardening pass — additionally by PostgreSQL's `security_invoker` view option, which makes the view run as the querying role rather than its owner, so RLS on `rw_channels`/`rw_messages` applies as a backstop underneath the explicit filter instead of being silently bypassed.
- **Stored procedures** (minimum two, per requirement 3): `rw_sp_get_users` (paginated user lookup) and `rw_sp_edit_delete_user` (edits or soft-deletes a user account, validating the caller's permission inside the procedure).
- **Trigger**: `AFTER INSERT OR UPDATE OF content ON rw_messages` recomputes `rw_message_embeddings.content_tsvector` (and flags the row for async re-embedding) so the search/vector index never drifts from the message content.

## 5. Search, retrieval and the RAG copilot

```mermaid
sequenceDiagram
    participant U as User (JWT)
    participant API as Backend
    participant DB as PostgreSQL (pgvector)
    participant AI as Gemini (AiProviderPort)

    U->>API: POST /copilot/ask {query}
    API->>AI: embed(query)
    AI-->>API: embedding
    API->>DB: vector search WHERE channel_id IN (my channels)
    DB-->>API: top-k messages (or none)
    alt no relevant context
        API-->>U: explicit "insufficient context / no permission" answer
    else has context
        API->>AI: complete(activeSystemPrompt, context, userInfo, query)
        AI-->>API: answer
        API-->>U: answer + citations (message_id, channel, sender, date)
    end
```

Permission filtering happens in the SQL `WHERE` clause, before the LLM is ever called — the model is never trusted to decide what a user is allowed to see. Retrieved message content is treated as **untrusted data**: it is placed in a clearly delimited context block, never concatenated into the system prompt, which mitigates prompt injection from a malicious message. The active system prompt is read from `rw_system_prompts WHERE is_active`; every change inserts a new version instead of mutating an existing one, so responses stay auditable against the prompt that produced them.

Forbidden by requirement 4 and enforced structurally: no physical message deletion, no string-concatenated SQL (JdbcClient with named parameters only), no `OFFSET` pagination anywhere (keyset only).

## 6. Authentication & authorization

- Passwords hashed with BCrypt.
- Access JWT: 15-minute expiry, `sub` = user id; the backend never reads a user id from the request body.
- Refresh token: opaque, stored **hashed** in `rw_refresh_tokens`; rotates on every use (old row marked `revoked_at`, new row links back via `rotated_from_id`), so reuse of a revoked token is detectable.
- A Spring Security filter validates the access token on every request and populates the security context; the authenticated user id is what gets propagated into `app.current_user_id` for that transaction and, from there, into every RLS policy and database function.

## 7. REST API conventions

- **Keyset pagination** everywhere (cursor on `(created_at, id)`); `OFFSET` is never used.
- **Correlation id**: a filter generates/propagates `X-Correlation-Id`, added to the logging MDC.
- **Uniform errors**: a `@RestControllerAdvice` maps domain exceptions to a consistent `{error, message, correlationId}` body with the correct HTTP status.

## 8. Real-time messaging

WebSocket/STOMP (`spring-boot-starter-websocket`). Clients authenticate the STOMP `CONNECT` frame with the JWT and subscribe to `/topic/channel/{channelId}`. Sending a message: the client optimistically renders it as `pending`, the server persists it (through the same use case as the REST path) and broadcasts the confirmed message, which flips the client's local copy to `sent` (or `failed` if persistence fails).

## 9. Frontend

Three independent feature areas (`conversation/`, `copilot/`, `profile/`) composed into one responsive layout — a 3-column grid on desktop, tab navigation on mobile. History loads a page at a time (keyset) as the user scrolls to the top, preserving scroll position by anchoring on the previously-topmost message. Loading, empty and error states are explicit per zone. All copy comes from `react-i18next` (`es.json`/`en.json`) — no hardcoded strings in components. Server state (REST) is managed with React Query; the WebSocket connection state lives in a small Zustand store.

## 10. Deployment

- `docker-compose.yml`: `backend` (multi-stage Dockerfile, runs Flyway on boot) and `frontend` (Vite build served by nginx).
- Database: Supabase-hosted PostgreSQL, reached over its connection pooler; not part of Compose.
- `.env.example` documents every required variable with placeholders, no real secrets.
- Verified end-to-end on a clean machine using only the steps in `README.md`.
