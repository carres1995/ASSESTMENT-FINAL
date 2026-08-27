package com.riwi.messaging.application.copilot;

import com.riwi.messaging.domain.copilot.CopilotRepository;
import com.riwi.messaging.domain.copilot.RetrievedMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

public interface AskCopilotUseCase {

    CopilotResult ask(UUID userId, String query);

    @Service
    class ServiceImpl implements AskCopilotUseCase {

        private static final String NO_CONTEXT =
                "I do not have enough authorized context to answer that question.";

        private final CopilotRepository copilotRepository;
        private final AiProviderPort aiProvider;

        public ServiceImpl(CopilotRepository copilotRepository, AiProviderPort aiProvider) {
            this.copilotRepository = copilotRepository;
            this.aiProvider = aiProvider;
        }

        @Override
        @Transactional
        public CopilotResult ask(UUID userId, String query) {
            if (query == null || query.isBlank()) {
                throw new IllegalArgumentException("Query must not be blank");
            }

            List<Float> queryEmbedding = aiProvider.embed(query.trim());
            List<RetrievedMessage> context = copilotRepository.retrieve(userId, queryEmbedding, 5);
            String answer;
            if (context.isEmpty()) {
                answer = NO_CONTEXT;
            } else {
                answer = aiProvider.complete(copilotRepository.activeSystemPrompt(), query.trim(), context);
            }
            copilotRepository.logQuery(userId, query.trim(), answer, estimateTokens(answer));

            List<CopilotResult.Citation> citations = context.stream()
                    .map(message -> new CopilotResult.Citation(
                            message.messageId(), message.channelId(), message.channelName(), message.senderName()))
                    .toList();
            return new CopilotResult(answer, citations);
        }

        private int estimateTokens(String text) {
            return Math.max(1, (text.length() + 3) / 4);
        }
    }
}