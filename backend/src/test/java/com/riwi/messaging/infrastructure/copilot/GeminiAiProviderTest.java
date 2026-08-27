package com.riwi.messaging.infrastructure.copilot;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiAiProviderTest {

    @Test
    void embedCallsGeminiEmbedding001WithOutputDimensionality768() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:embedContent?key=test-key"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"content":{"parts":[{"text":"hello"}]},"outputDimensionality":768}
                        """))
                .andRespond(withSuccess("""
                        {"embedding":{"values":[0.1,0.2,0.3]}}
                        """, MediaType.APPLICATION_JSON));

        GeminiAiProvider provider = new GeminiAiProvider(builder, "test-key", "gemini-2.5-flash");

        List<Float> embedding = provider.embed("hello");

        assertEquals(List.of(0.1f, 0.2f, 0.3f), embedding);
        server.verify();
    }
}
