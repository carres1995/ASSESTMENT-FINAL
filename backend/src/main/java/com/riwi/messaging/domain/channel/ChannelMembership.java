package com.riwi.messaging.domain.channel;

import java.util.UUID;

public record ChannelMembership(UUID channelId, UUID userId, String role) {
}
