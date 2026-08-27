package com.riwi.messaging.application.seed;

import com.riwi.messaging.application.message.MessageUseCase;
import com.riwi.messaging.domain.auth.UserCredentials;
import com.riwi.messaging.domain.auth.UserCredentialsRepository;
import com.riwi.messaging.domain.channel.ChannelRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface SeedUseCase {

    SeedResult run(SeedCorpus corpus);

    record SeedResult(int usersCreated, int channelsCreated, int membersAdded, int messagesCreated) {
    }

    @Service
    class ServiceImpl implements SeedUseCase {

        private final UserCredentialsRepository userCredentialsRepository;
        private final ChannelRepository channelRepository;
        private final MessageUseCase messageUseCase;
        private final PasswordEncoder passwordEncoder;
        private final String defaultPassword;

        public ServiceImpl(
                UserCredentialsRepository userCredentialsRepository,
                ChannelRepository channelRepository,
                MessageUseCase messageUseCase,
                PasswordEncoder passwordEncoder,
                @Value("${app.seed.default-password:Riwi123!}") String defaultPassword) {
            this.userCredentialsRepository = userCredentialsRepository;
            this.channelRepository = channelRepository;
            this.messageUseCase = messageUseCase;
            this.passwordEncoder = passwordEncoder;
            this.defaultPassword = defaultPassword;
        }

        @Override
        @Transactional
        public SeedResult run(SeedCorpus corpus) {
            Map<String, UUID> userIdByEmail = new HashMap<>();
            int usersCreated = 0;
            for (SeedCorpus.SeedUser user : corpus.users()) {
                Optional<UserCredentials> existing = userCredentialsRepository.findActiveByEmail(user.email());
                UUID userId;
                if (existing.isPresent()) {
                    userId = existing.get().id();
                } else {
                    userId = userCredentialsRepository.create(
                            user.email(), passwordEncoder.encode(defaultPassword), user.fullName(), user.position());
                    usersCreated++;
                }
                userIdByEmail.put(user.email(), userId);
            }

            Map<String, UUID> channelIdByName = new HashMap<>();
            Set<String> newlyCreatedChannels = new HashSet<>();
            int channelsCreated = 0;
            int membersAdded = 0;
            for (SeedCorpus.SeedChannel channel : corpus.channels()) {
                UUID creatorId = userIdByEmail.get(channel.members().get(0));
                Optional<UUID> existingChannelId = channelRepository.findIdByNameForUser(creatorId, channel.name());
                if (existingChannelId.isPresent()) {
                    channelIdByName.put(channel.name(), existingChannelId.get());
                    continue;
                }

                UUID channelId = channelRepository.create(channel.name(), channel.type(), creatorId);
                channelsCreated++;
                for (String memberEmail : channel.members().subList(1, channel.members().size())) {
                    channelRepository.addMember(channelId, creatorId, userIdByEmail.get(memberEmail));
                    membersAdded++;
                }
                channelIdByName.put(channel.name(), channelId);
                newlyCreatedChannels.add(channel.name());
            }

            int messagesCreated = 0;
            for (SeedCorpus.SeedMessage message : corpus.messages()) {
                if (!newlyCreatedChannels.contains(message.channel())) {
                    continue;
                }
                messageUseCase.send(
                        userIdByEmail.get(message.sender()), channelIdByName.get(message.channel()), message.content());
                messagesCreated++;
            }

            return new SeedResult(usersCreated, channelsCreated, membersAdded, messagesCreated);
        }
    }
}
