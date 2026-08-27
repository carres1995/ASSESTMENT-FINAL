package com.riwi.messaging.domain.channel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelRepository {

    List<ChannelSummary> findConversationsForUser(UUID userId);

    ChannelMembership addMember(UUID channelId, UUID actorId, UUID newMemberId);

    Optional<UUID> findIdByNameForUser(UUID userId, String name);

    UUID create(String name, String type, UUID creatorId);

    Optional<UUID> findDirectChannelBetween(UUID userId, UUID peerId);
}