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
