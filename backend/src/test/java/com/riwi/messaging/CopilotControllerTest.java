package com.riwi.messaging;

import com.riwi.messaging.infrastructure.copilot.LocalAiProvider;
import com.riwi.messaging.infrastructure.copilot.PgVectorFormat;
import com.riwi.messaging.infrastructure.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CopilotControllerTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private UUID userId;
    private UUID visibleChannelId;
    private UUID privateChannelId;

    @BeforeEach
    void insertAuthorizedAndPrivateContext() throws Exception {
        userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        visibleChannelId = UUID.randomUUID();
        privateChannelId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, userId);
            insertUser(connection, otherUserId);
            insertChannel(connection, visibleChannelId, "authorized-channel");
            insertChannel(connection, privateChannelId, "private-channel");
            insertMembership(connection, visibleChannelId, userId);
            insertMembership(connection, privateChannelId, otherUserId);
            insertMessage(connection, visibleChannelId, userId, "El despliegue del backend esta listo");
            insertMessage(connection, privateChannelId, otherUserId, "Secreto privado del backend");
            insertPrompt(connection);
        }
    }

    @Test
    void answersOnlyFromAuthorizedContextAndReturnsCitations() throws Exception {
        mockMvc.perform(post("/api/v1/copilot/ask")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(userId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"query\":\"backend\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(
                        "Authorized context found for your question. The most relevant message says: \"El despliegue del backend esta listo\""))
                .andExpect(jsonPath("$.citations[0].channelId").value(visibleChannelId.toString()))
                .andExpect(jsonPath("$.citations[1]").doesNotExist());
    }

    @Test
    void answersHonestlyWhenNoAuthorizedContextExists() throws Exception {
        mockMvc.perform(post("/api/v1/copilot/ask")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(userId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"query\":\"confidential finance\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(
                        "I do not have enough authorized context to answer that question."))
                .andExpect(jsonPath("$.citations").isEmpty());
    }

    private void insertUser(Connection connection, UUID id) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_users (id, email, password_hash, full_name) VALUES (?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, "copilot-" + id + "@example.com");
            statement.setString(3, "unused");
            statement.setString(4, "Copilot User");
            statement.executeUpdate();
        }
    }

    private void insertChannel(Connection connection, UUID id, String name) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_channels (id, name, type) VALUES (?, ?, 'group')")) {
            statement.setObject(1, id);
            statement.setString(2, name);
            statement.executeUpdate();
        }
    }

    private void insertMembership(Connection connection, UUID channelId, UUID userId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id) VALUES (?, ?)")) {
            statement.setObject(1, channelId);
            statement.setObject(2, userId);
            statement.executeUpdate();
        }
    }

    private void insertMessage(Connection connection, UUID channelId, UUID userId, String content) throws Exception {
        UUID messageId;
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content) VALUES (?, ?, ?) RETURNING id")) {
            statement.setObject(1, channelId);
            statement.setObject(2, userId);
            statement.setString(3, content);
            var result = statement.executeQuery();
            result.next();
            messageId = (UUID) result.getObject(1);
        }
        // The trigger nulls the embedding on write (V8); production code re-embeds
        // via MessageUseCase after send/edit. This bypasses the API, so it must
        // reproduce that step with the same local fallback embedding.
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rw_message_embeddings SET embedding = ?::vector WHERE message_id = ?")) {
            statement.setString(1, PgVectorFormat.toLiteral(new LocalAiProvider().embed(content)));
            statement.setObject(2, messageId);
            statement.executeUpdate();
        }
    }

    private void insertPrompt(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
            "UPDATE rw_system_prompts SET is_active = false")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO rw_system_prompts (version, content, is_active) "
                + "VALUES ((SELECT COALESCE(MAX(version), 0) + 1 FROM rw_system_prompts), ?, true)")) {
            statement.setString(1, "Answer only from authorized context.");
            statement.executeUpdate();
        }
    }
}