package com.riwi.messaging.application.channel;

import com.riwi.messaging.domain.channel.ChannelMembership;
import com.riwi.messaging.domain.channel.ChannelRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

public interface AddChannelMemberUseCase {

    ChannelMembership addMember(UUID channelId, UUID actorId, UUID newMemberId);

    @Service
    class ServiceImpl implements AddChannelMemberUseCase {

        private final ChannelRepository channelRepository;

        public ServiceImpl(ChannelRepository channelRepository) {
            this.channelRepository = channelRepository;
        }

        @Override
        @Transactional
        public ChannelMembership addMember(UUID channelId, UUID actorId, UUID newMemberId) {
            return channelRepository.addMember(channelId, actorId, newMemberId);
        }
    }
}
