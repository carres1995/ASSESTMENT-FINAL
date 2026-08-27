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
