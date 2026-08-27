package com.riwi.messaging.application.channel;

import com.riwi.messaging.domain.channel.ChannelRepository;
import com.riwi.messaging.domain.channel.ChannelSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

public interface ListConversationsUseCase {

    List<ChannelSummary> list(UUID userId);

    @Service
    class ServiceImpl implements ListConversationsUseCase {

        private final ChannelRepository channelRepository;

        public ServiceImpl(ChannelRepository channelRepository) {
            this.channelRepository = channelRepository;
        }

        @Override
        @Transactional(readOnly = true)
        public List<ChannelSummary> list(UUID userId) {
            return channelRepository.findConversationsForUser(userId);
        }
    }
}