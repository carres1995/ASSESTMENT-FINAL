package com.riwi.messaging.domain.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface MessageRepository {

    List<Message> findHistory(UUID userId, UUID channelId, Instant cursorCreatedAt, UUID cursorId, int limit);

    Message send(UUID userId, UUID channelId, String content);

    Message edit(UUID userId, UUID messageId, String content);

    void delete(UUID userId, UUID messageId);

    List<MessageSearchResult> search(UUID userId, String query, Instant cursorCreatedAt, UUID cursorId, int limit);

    void updateEmbedding(UUID messageId, List<Float> embedding);
}