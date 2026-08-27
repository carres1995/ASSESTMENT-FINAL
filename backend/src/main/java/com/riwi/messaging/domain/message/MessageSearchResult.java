package com.riwi.messaging.domain.message;

import java.time.Instant;
import java.util.UUID;

public record MessageSearchResult(
        UUID id,
        UUID channelId,
        String channelName,
        UUID senderId,
        String senderName,
        String content,
        String highlightedContent,
        Instant createdAt) {
}