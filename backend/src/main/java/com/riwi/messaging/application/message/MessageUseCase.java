package com.riwi.messaging.application.message;

import com.riwi.messaging.application.copilot.AiProviderPort;
import com.riwi.messaging.domain.message.Message;
import com.riwi.messaging.domain.message.MessageRepository;
import com.riwi.messaging.domain.message.MessageSearchResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface MessageUseCase {

    List<Message> history(UUID userId, UUID channelId, Instant cursorCreatedAt, UUID cursorId, int limit);

    Message send(UUID userId, UUID channelId, String content);

    Message edit(UUID userId, UUID messageId, String content);

    void delete(UUID userId, UUID messageId);

    List<MessageSearchResult> search(UUID userId, String query, Instant cursorCreatedAt, UUID cursorId, int limit);

    @Service
    class ServiceImpl implements MessageUseCase {

        private final MessageRepository messageRepository;
        private final AiProviderPort aiProvider;

        public ServiceImpl(MessageRepository messageRepository, AiProviderPort aiProvider) {
            this.messageRepository = messageRepository;
            this.aiProvider = aiProvider;
        }

        @Override
        @Transactional(readOnly = true)
        public List<Message> history(UUID userId, UUID channelId, Instant cursorCreatedAt, UUID cursorId, int limit) {
            int safeLimit = Math.min(Math.max(limit, 1), 100);
            return messageRepository.findHistory(userId, channelId, cursorCreatedAt, cursorId, safeLimit);
        }

        @Override
        @Transactional
        public Message send(UUID userId, UUID channelId, String content) {
            if (content == null || content.isBlank() || content.length() > 10_000) {
                throw new IllegalArgumentException("Message content must contain 1 to 10000 characters");
            }
            Message message = messageRepository.send(userId, channelId, content.trim());
            messageRepository.updateEmbedding(message.id(), aiProvider.embed(message.content()));
            return message;
        }

        @Override
        @Transactional
        public Message edit(UUID userId, UUID messageId, String content) {
            if (content == null || content.isBlank() || content.length() > 10_000) {
                throw new IllegalArgumentException("Message content must contain 1 to 10000 characters");
            }
            Message message = messageRepository.edit(userId, messageId, content.trim());
            messageRepository.updateEmbedding(message.id(), aiProvider.embed(message.content()));
            return message;
        }

        @Override
        @Transactional
        public void delete(UUID userId, UUID messageId) {
            messageRepository.delete(userId, messageId);
        }

        @Override
        @Transactional(readOnly = true)
        public List<MessageSearchResult> search(
                UUID userId, String query, Instant cursorCreatedAt, UUID cursorId, int limit) {
            if (query == null || query.isBlank()) {
                throw new IllegalArgumentException("Search query must not be blank");
            }
            int safeLimit = Math.min(Math.max(limit, 1), 100);
            return messageRepository.search(userId, query.trim(), cursorCreatedAt, cursorId, safeLimit);
        }
    }
}