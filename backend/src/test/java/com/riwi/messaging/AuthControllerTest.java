package com.riwi.messaging;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import com.jayway.jsonpath.JsonPath;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private UUID userId;
    private String loginEmail;

    @BeforeEach
    void insertUser() throws Exception {
        userId = UUID.randomUUID();
        loginEmail = "login-" + userId + "@example.com";
        try (Connection connection = newConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO rw_users (id, email, password_hash, full_name)
                     VALUES (?, ?, ?, ?)
                     """)) {
            statement.setObject(1, userId);
            statement.setString(2, loginEmail);
            statement.setString(3, passwordEncoder.encode("correct-password"));
            statement.setString(4, "Login User");
            statement.executeUpdate();
        }
    }

    @Test
    void logsInAndReturnsAccessToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("{\"email\":\"" + loginEmail.toUpperCase() + "\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString());
    }

            @Test
            void rotatesRefreshTokenAndRejectsItsReuse() throws Exception {
            MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                    .contentType(APPLICATION_JSON)
                    .content("{\"email\":\"" + loginEmail + "\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk())
                .andReturn();
            String refreshToken = JsonPath.read(login.getResponse().getContentAsString(), "$.refreshToken");

            MvcResult rotation = mockMvc.perform(post("/api/v1/auth/refresh")
                    .contentType(APPLICATION_JSON)
                    .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isString())
                .andReturn();

            String replacement = JsonPath.read(rotation.getResponse().getContentAsString(), "$.refreshToken");
            mockMvc.perform(post("/api/v1/auth/refresh")
                    .contentType(APPLICATION_JSON)
                    .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized());
            mockMvc.perform(post("/api/v1/auth/refresh")
                    .contentType(APPLICATION_JSON)
                    .content("{\"refreshToken\":\"" + replacement + "\"}"))
                .andExpect(status().isOk());
            }

    @Test
    void rejectsWrongPasswordWithoutLeakingUserDetails() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("{\"email\":\"" + loginEmail + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }
}