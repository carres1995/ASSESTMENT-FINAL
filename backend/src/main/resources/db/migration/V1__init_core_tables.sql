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
