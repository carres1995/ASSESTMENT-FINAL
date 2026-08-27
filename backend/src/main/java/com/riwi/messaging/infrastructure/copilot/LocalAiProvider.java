package com.riwi.messaging.infrastructure.copilot;

import com.riwi.messaging.application.copilot.AiProviderPort;
import com.riwi.messaging.domain.copilot.RetrievedMessage;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

@Component
@Primary
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "local", matchIfMissing = true)
public class LocalAiProvider implements AiProviderPort {

    private static final int DIMENSIONS = 768;

    @Override
    public String complete(String systemPrompt, String query, List<RetrievedMessage> context) {
        RetrievedMessage first = context.get(0);
        return "Authorized context found for your question. The most relevant message says: \""
                + first.content() + "\"";
    }

    /**
     * No network call: a deterministic hashed bag-of-words vector so cosine
     * similarity in Postgres still reflects real word overlap (dev/test
     * fallback when no Gemini API key is configured -- see AiProviderPort).
     */
    @Override
    public List<Float> embed(String text) {
        double[] vector = new double[DIMENSIONS];
        for (String token : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (token.isBlank()) {
                continue;
            }
            int bucket = Math.floorMod(token.hashCode(), DIMENSIONS);
            vector[bucket] += 1.0;
        }
        double norm = Math.sqrt(java.util.Arrays.stream(vector).map(v -> v * v).sum());
        List<Float> result = new java.util.ArrayList<>(DIMENSIONS);
        for (double component : vector) {
            result.add(norm == 0 ? 0f : (float) (component / norm));
        }
        return result;
    }
}