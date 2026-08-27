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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserControllerTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private UUID callerId;
    private UUID otherUserId;

    @BeforeEach
    void insertUsers() throws Exception {
        callerId = UUID.randomUUID();
        otherUserId = UUID.randomUUID();
        try (Connection connection = newConnection()) {
            insertUser(connection, callerId, "caller-" + callerId + "@example.com", "Caller");
            insertUser(connection, otherUserId, "other-" + otherUserId + "@example.com", "Other Person");
        }
    }

    @Test
    void listsUsersExcludingTheCaller() throws Exception {
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccessToken(callerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + otherUserId + "')]").exists())
                .andExpect(jsonPath("$[?(@.id=='" + callerId + "')]").doesNotExist());
    }

    private void insertUser(Connection connection, UUID id, String email, String fullName) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO rw_users (id, email, password_hash, full_name) VALUES (?, ?, 'unused', ?)")) {
            statement.setObject(1, id);
            statement.setString(2, email);
            statement.setString(3, fullName);
            statement.executeUpdate();
        }
    }
}
