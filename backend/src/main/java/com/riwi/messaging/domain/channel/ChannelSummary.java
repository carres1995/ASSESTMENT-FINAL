package com.riwi.messaging.domain.channel;

import java.time.Instant;
import java.util.UUID;

public record ChannelSummary(
        UUID channelId,
        String channelName,
        String channelType,
        UUID lastMessageId,
        String lastMessageContent,
        Instant lastMessageAt,
        long unreadCount) {
}