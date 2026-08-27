package com.riwi.messaging.application.channel;

import com.riwi.messaging.domain.channel.ChannelRepository;
import com.riwi.messaging.domain.user.UserDirectoryRepository;
import com.riwi.messaging.domain.user.UserSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.UUID;

public interface StartDirectConversationUseCase {

    DirectConversationResult start(UUID callerId, UUID peerId);

    record DirectConversationResult(UUID channelId, String channelName) {
    }

    @Service
    class ServiceImpl implements StartDirectConversationUseCase {

        private final ChannelRepository channelRepository;
        private final UserDirectoryRepository userDirectoryRepository;

        public ServiceImpl(ChannelRepository channelRepository, UserDirectoryRepository userDirectoryRepository) {
            this.channelRepository = channelRepository;
            this.userDirectoryRepository = userDirectoryRepository;
        }

        @Override
        @Transactional
        public DirectConversationResult start(UUID callerId, UUID peerId) {
            if (callerId.equals(peerId)) {
                throw new IllegalArgumentException("Cannot start a conversation with yourself");
            }

            var existingChannelId = channelRepository.findDirectChannelBetween(callerId, peerId);
            if (existingChannelId.isPresent()) {
                return new DirectConversationResult(existingChannelId.get(), null);
            }

            UserSummary caller = userDirectoryRepository.findById(callerId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Caller not found"));
            UserSummary peer = userDirectoryRepository.findById(peerId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

            String channelName = caller.fullName() + " & " + peer.fullName();
            UUID channelId = channelRepository.create(channelName, "direct", callerId);
            channelRepository.addMember(channelId, callerId, peerId);
            return new DirectConversationResult(channelId, channelName);
        }
    }
}
