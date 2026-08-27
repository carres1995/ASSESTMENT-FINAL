package com.riwi.messaging.infrastructure.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class RlsSessionContext {

    private final JdbcClient jdbcClient;

    public RlsSessionContext(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void setCurrentUser(UUID userId) {
        jdbcClient.sql("SELECT set_config('app.current_user_id', :userId, true)")
                .param("userId", userId.toString())
                .query(String.class)
                .single();
    }
}