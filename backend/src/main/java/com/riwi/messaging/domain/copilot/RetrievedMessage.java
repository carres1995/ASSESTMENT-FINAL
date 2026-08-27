package com.riwi.messaging.domain.copilot;

import java.time.Instant;
import java.util.UUID;

public record RetrievedMessage(
        UUID messageId,
        UUID channelId,
        String channelName,
        UUID senderId,
        String senderName,
        String content,
        Instant createdAt) {
}