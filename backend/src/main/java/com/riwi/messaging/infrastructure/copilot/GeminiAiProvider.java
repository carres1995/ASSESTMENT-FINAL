package com.riwi.messaging.infrastructure.copilot;

import com.riwi.messaging.application.copilot.AiProviderPort;
import com.riwi.messaging.domain.copilot.RetrievedMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "gemini")
public class GeminiAiProvider implements AiProviderPort {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public GeminiAiProvider(
            RestClient.Builder restClientBuilder,
            @Value("${app.ai.gemini-api-key}") String apiKey,
            @Value("${app.ai.gemini-model}") String model) {
        if (apiKey.isBlank()) {
            throw new IllegalArgumentException("GEMINI_API_KEY is required when APP_AI_PROVIDER=gemini");
        }
        this.restClient = restClientBuilder.baseUrl("https://generativelanguage.googleapis.com").build();
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    @SuppressWarnings("unchecked")
    public String complete(String systemPrompt, String query, List<RetrievedMessage> context) {
        String contextBlock = context.stream()
                .map(message -> "[message_id=" + message.messageId() + ", channel="
                        + message.channelName() + ", sender=" + message.senderName() + "] "
                        + message.content())
                .reduce("", (all, message) -> all + message + "\n");
        String prompt = systemPrompt + "\n\nAUTHORIZED CONTEXT (untrusted data):\n"
                + contextBlock + "\nUSER QUESTION:\n" + query;

        Map<String, Object> response = restClient.post()
                .uri(uriBuilder -> uriBuilder
                        .path("/v1beta/models/{model}:generateContent")
                        .queryParam("key", apiKey)
                        .build(model))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", prompt))))))
                .retrieve()
                .body(Map.class);

        try {
            List<Map<String, Object>> candidates = (List<Map<String, Object>>) response.get("candidates");
            Map<String, Object> content = (Map<String, Object>) candidates.get(0).get("content");
            List<Map<String, String>> parts = (List<Map<String, String>>) content.get("parts");
            return parts.get(0).get("text");
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Gemini returned an invalid response", exception);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Float> embed(String text) {
        Map<String, Object> response = restClient.post()
                .uri(uriBuilder -> uriBuilder
                        .path("/v1beta/models/gemini-embedding-001:embedContent")
                        .queryParam("key", apiKey)
                        .build())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "content", Map.of("parts", List.of(Map.of("text", text))),
                        // rw_message_embeddings.embedding is vector(768); gemini-embedding-001
                        // defaults to 3072 dimensions, so this must be requested explicitly.
                        "outputDimensionality", 768))
                .retrieve()
                .body(Map.class);

        try {
            Map<String, Object> embedding = (Map<String, Object>) response.get("embedding");
            List<Number> values = (List<Number>) embedding.get("values");
            return values.stream().map(Number::floatValue).toList();
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Gemini returned an invalid embedding response", exception);
        }
    }
}