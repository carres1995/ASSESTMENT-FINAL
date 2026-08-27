package com.riwi.messaging;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChannelControllerTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private UUID userId;
    private UUID visibleChannelId;

    @BeforeEach
    void insertUserAndChannels() throws Exception {
        userId = UUID.randomUUID();
        visibleChannelId = UUID.randomUUID();
        UUID hiddenChannelId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, userId, "channels-" + userId + "@example.com");
            insertUser(connection, otherUserId, "other-" + otherUserId + "@example.com");
            insertChannel(connection, visibleChannelId, "visible-channel");
            insertChannel(connection, hiddenChannelId, "hidden-channel");
            insertMembership(connection, visibleChannelId, userId);
            insertMembership(connection, hiddenChannelId, otherUserId);
        }
    }

    @Test
    void returnsOnlyChannelsBelongingToTokenSubject() throws Exception {
        mockMvc.perform(get("/api/v1/channels")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].channelId").value(visibleChannelId.toString()))
                .andExpect(jsonPath("$[0].channelName").value("visible-channel"))
                .andExpect(jsonPath("$[1]").doesNotExist());
    }

    @Test
    void adminCanAddMemberButRegularMemberCannot() throws Exception {
        UUID newMemberId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, newMemberId, "new-member-" + newMemberId + "@example.com");
            insertUser(connection, adminId, "admin-" + adminId + "@example.com");
            insertMembershipWithRole(connection, visibleChannelId, adminId, "admin");
        }

        mockMvc.perform(post("/api/v1/channels/" + visibleChannelId + "/members")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(userId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"userId\":\"" + newMemberId + "\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/channels/" + visibleChannelId + "/members")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(adminId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"userId\":\"" + newMemberId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(newMemberId.toString()))
                .andExpect(jsonPath("$.role").value("member"));

        mockMvc.perform(get("/api/v1/channels")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(newMemberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].channelId").value(visibleChannelId.toString()));
    }

    @Test
    void startingDirectConversationTwiceReusesTheSameChannel() throws Exception {
        UUID callerId = UUID.randomUUID();
        UUID peerId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, callerId, "direct-caller-" + callerId + "@example.com");
            insertUser(connection, peerId, "direct-peer-" + peerId + "@example.com");
        }

        var first = mockMvc.perform(post("/api/v1/channels/direct")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(callerId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"peerUserId\":\"" + peerId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channelId").isString())
                .andReturn();
        String firstChannelId = com.jayway.jsonpath.JsonPath.read(
                first.getResponse().getContentAsString(), "$.channelId");

        var second = mockMvc.perform(post("/api/v1/channels/direct")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(callerId))
                        .contentType(APPLICATION_JSON)
                        .content("{\"peerUserId\":\"" + peerId + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String secondChannelId = com.jayway.jsonpath.JsonPath.read(
                second.getResponse().getContentAsString(), "$.channelId");

        org.junit.jupiter.api.Assertions.assertEquals(firstChannelId, secondChannelId);

        mockMvc.perform(get("/api/v1/channels")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(peerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].channelId").value(firstChannelId));
    }

    private void insertUser(Connection connection, UUID id, String email) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_users (id, email, password_hash, full_name) VALUES (?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, email);
            statement.setString(3, "unused");
            statement.setString(4, "Test User");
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

    private void insertMembership(Connection connection, UUID channelId, UUID memberId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id) VALUES (?, ?)")) {
            statement.setObject(1, channelId);
            statement.setObject(2, memberId);
            statement.executeUpdate();
        }
    }

    private void insertMembershipWithRole(Connection connection, UUID channelId, UUID memberId, String role)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_channel_members (channel_id, user_id, role) VALUES (?, ?, ?)")) {
            statement.setObject(1, channelId);
            statement.setObject(2, memberId);
            statement.setString(3, role);
            statement.executeUpdate();
        }
    }
}