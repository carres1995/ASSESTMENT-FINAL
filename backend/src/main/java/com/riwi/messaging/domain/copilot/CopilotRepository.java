package com.riwi.messaging.domain.copilot;

import java.util.List;
import java.util.UUID;

public interface CopilotRepository {

    List<RetrievedMessage> retrieve(UUID userId, List<Float> queryEmbedding, int limit);

    String activeSystemPrompt();

    void logQuery(UUID userId, String query, String response, int tokensUsed);
}