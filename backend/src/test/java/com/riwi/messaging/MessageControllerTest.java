package com.riwi.messaging;

import com.jayway.jsonpath.JsonPath;
import com.riwi.messaging.infrastructure.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MessageControllerTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private UUID userId;
    private UUID channelId;
    private UUID privateChannelId;

    @BeforeEach
    void insertUserAndChannels() throws Exception {
        userId = UUID.randomUUID();
        channelId = UUID.randomUUID();
        privateChannelId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, userId);
            insertChannel(connection, channelId, "messages-channel");
            insertChannel(connection, privateChannelId, "private-channel");
            insertMembership(connection, channelId, userId);
        }
    }

    @Test
    void sendsAndReadsMessagesUsingTheTokenActor() throws Exception {
        String token = tokenProvider.issueAccessToken(userId);
        MvcResult sent = mockMvc.perform(post("/api/v1/channels/" + channelId + "/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("{\"content\":\"Mensaje integrado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderId").value(userId.toString()))
                .andExpect(jsonPath("$.content").value("Mensaje integrado"))
                .andReturn();

        String messageId = JsonPath.read(sent.getResponse().getContentAsString(), "$.id");
        mockMvc.perform(get("/api/v1/channels/" + channelId + "/messages")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(messageId));
    }

    @Test
    void doesNotReadAChannelTheTokenActorDoesNotBelongTo() throws Exception {
        mockMvc.perform(get("/api/v1/channels/" + privateChannelId + "/messages")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

            @Test
            void searchesOnlyPermittedMessagesAndHighlightsMatches() throws Exception {
            String token = tokenProvider.issueAccessToken(userId);
            mockMvc.perform(post("/api/v1/channels/" + channelId + "/messages")
                    .header("Authorization", "Bearer " + token)
                    .contentType(APPLICATION_JSON)
                    .content("{\"content\":\"La entrega del backend esta lista\"}"))
                .andExpect(status().isOk());

            mockMvc.perform(get("/api/v1/messages/search?q=backend")
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("La entrega del backend esta lista"))
                .andExpect(jsonPath("$[0].highlightedContent").value("La entrega del <mark>backend</mark> esta lista"));

            try (Connection connection = newConnection()) {
                insertMessage(connection, privateChannelId, userId, "backend privado no visible");
            }
            mockMvc.perform(get("/api/v1/messages/search?q=privado")
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
            }

            @Test
            void editsWithHistoryAndSoftDeletesMessages() throws Exception {
            String token = tokenProvider.issueAccessToken(userId);
            MvcResult sent = mockMvc.perform(post("/api/v1/channels/" + channelId + "/messages")
                    .header("Authorization", "Bearer " + token)
                    .contentType(APPLICATION_JSON)
                    .content("{\"content\":\"Original\"}"))
                .andExpect(status().isOk())
                .andReturn();
            String messageId = JsonPath.read(sent.getResponse().getContentAsString(), "$.id");

            mockMvc.perform(patch("/api/v1/channels/" + channelId + "/messages/" + messageId)
                    .header("Authorization", "Bearer " + token)
                    .contentType(APPLICATION_JSON)
                    .content("{\"content\":\"Edited\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Edited"));

            try (Connection connection = newConnection();
                 PreparedStatement statement = connection.prepareStatement(
                     "SELECT previous_content FROM rw_message_edit_history WHERE message_id = ?")) {
                statement.setObject(1, UUID.fromString(messageId));
                var result = statement.executeQuery();
                org.junit.jupiter.api.Assertions.assertTrue(result.next());
                org.junit.jupiter.api.Assertions.assertEquals("Original", result.getString(1));
            }

            mockMvc.perform(delete("/api/v1/channels/" + channelId + "/messages/" + messageId)
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/channels/" + channelId + "/messages")
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

            try (Connection connection = newConnection();
                 PreparedStatement statement = connection.prepareStatement(
                     "SELECT deleted_at FROM rw_messages WHERE id = ?")) {
                statement.setObject(1, UUID.fromString(messageId));
                var result = statement.executeQuery();
                org.junit.jupiter.api.Assertions.assertTrue(result.next());
                org.junit.jupiter.api.Assertions.assertNotNull(result.getTimestamp(1));
            }
            }

    private void insertUser(Connection connection, UUID id) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_users (id, email, password_hash, full_name) VALUES (?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, "messages-" + id + "@example.com");
            statement.setString(3, "unused");
            statement.setString(4, "Message User");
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

    private void insertMessage(Connection connection, UUID channelId, UUID senderId, String content) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_messages (channel_id, sender_id, content) VALUES (?, ?, ?)")) {
            statement.setObject(1, channelId);
            statement.setObject(2, senderId);
            statement.setString(3, content);
            statement.executeUpdate();
        }
    }
}