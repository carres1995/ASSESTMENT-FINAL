package com.riwi.messaging.domain.message;

import java.time.Instant;
import java.util.UUID;

public record Message(
        UUID id,
        UUID channelId,
        UUID senderId,
        String senderName,
        String content,
        String status,
        Instant createdAt) {
}