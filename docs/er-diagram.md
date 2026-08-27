# Entity-Relation Model and Normalization (up to 3NF)

## Normal form justification

**1NF (atomic values, no repeating groups):** every column holds a single value — there is no `previous_contents[]` or `read_by[]` array packed into one row. That is exactly why message edits (`rw_message_edit_history`) and read receipts (`rw_message_read_status`) are their own tables instead of repeating columns on `rw_messages`.

**2NF (no partial dependency on part of a composite key):** only two tables have a composite primary key:
- `rw_channel_members (channel_id, user_id)` — `role` and `joined_at` depend on the *combination* (a role is scoped to that channel, not global to the user).
- `rw_message_read_status (message_id, user_id)` — `read_at` depends on both together, not on either alone.

No column depends on only half of a composite key, so there is no 2NF violation. Every other table uses a single surrogate `id`, where 2NF violations cannot occur by construction.

**3NF (no transitive dependency):** no non-key column depends on another non-key column. The concrete violation this design avoids: if `channel_name` or `sender_email` were stored directly on `rw_messages`, those values would depend on `channel_id`/`sender_id` — not on the message's own primary key — which is a textbook transitive dependency. Instead they stay as foreign keys, resolved with a join against `rw_channels`/`rw_users`.

## Diagram

```mermaid
erDiagram
    RW_USERS ||--o{ RW_CHANNEL_MEMBERS : "is member of"
    RW_CHANNELS ||--o{ RW_CHANNEL_MEMBERS : "has"
    RW_CHANNELS ||--o{ RW_MESSAGES : "contains"
    RW_USERS ||--o{ RW_MESSAGES : "sends"
    RW_MESSAGES ||--o{ RW_MESSAGE_EDIT_HISTORY : "has edits"
    RW_MESSAGES ||--o{ RW_MESSAGE_READ_STATUS : "has reads"
    RW_USERS ||--o{ RW_MESSAGE_READ_STATUS : "reads"
    RW_MESSAGES ||--|| RW_MESSAGE_EMBEDDINGS : "has vector"
    RW_USERS ||--o{ RW_REFRESH_TOKENS : "owns"
    RW_USERS ||--o{ RW_COPILOT_QUERIES : "asks"
    RW_CHANNELS ||--o{ RW_COPILOT_QUERIES : "gives context to"

    RW_USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar position
        timestamptz created_at
    }
    RW_CHANNELS {
        uuid id PK
        varchar name
        varchar type "direct | group"
        timestamptz created_at
    }
    RW_CHANNEL_MEMBERS {
        uuid channel_id PK,FK
        uuid user_id PK,FK
        varchar role
        timestamptz joined_at
    }
    RW_MESSAGES {
        uuid id PK
        uuid channel_id FK
        uuid sender_id FK
        text content
        varchar status "pending|sent|failed"
        timestamptz created_at
        timestamptz updated_at
        timestamptz deleted_at "soft delete"
    }
    RW_MESSAGE_EDIT_HISTORY {
        uuid id PK
        uuid message_id FK
        text previous_content
        timestamptz edited_at
    }
    RW_MESSAGE_READ_STATUS {
        uuid message_id PK,FK
        uuid user_id PK,FK
        timestamptz read_at
    }
    RW_MESSAGE_EMBEDDINGS {
        uuid message_id PK,FK
        vector embedding
        tsvector content_tsvector
    }
    RW_REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash
        timestamptz expires_at
        timestamptz revoked_at
        uuid rotated_from_id FK
    }
    RW_COPILOT_QUERIES {
        uuid id PK
        uuid user_id FK
        uuid channel_id FK
        text query
        text response
        int tokens_used
        timestamptz created_at
    }
    RW_SYSTEM_PROMPTS {
        uuid id PK
        int version UK
        text content
        boolean is_active
        timestamptz created_at
    }
```

`RW_SYSTEM_PROMPTS` has no foreign key relationship to any other entity — it is a standalone versioned catalog, queried by the application via `is_active = true` rather than being an attribute of a channel or user.

## Deliverable note

Export this diagram as PDF or image (e.g. via the Mermaid CLI or a Mermaid-rendering editor) to satisfy the "ER model in PDF or image" deliverable; this Markdown file is the source of truth kept in version control.
