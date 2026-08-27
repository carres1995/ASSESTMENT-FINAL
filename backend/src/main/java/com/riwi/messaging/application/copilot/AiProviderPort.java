package com.riwi.messaging.application.copilot;

import com.riwi.messaging.domain.copilot.RetrievedMessage;

import java.util.List;

public interface AiProviderPort {

    String complete(String systemPrompt, String query, List<RetrievedMessage> context);

    List<Float> embed(String text);
}