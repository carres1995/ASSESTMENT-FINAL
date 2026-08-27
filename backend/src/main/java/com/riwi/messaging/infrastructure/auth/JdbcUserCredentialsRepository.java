package com.riwi.messaging.infrastructure.auth;

import com.riwi.messaging.domain.auth.UserCredentials;
import com.riwi.messaging.domain.auth.UserCredentialsRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcUserCredentialsRepository implements UserCredentialsRepository {

    private final JdbcClient jdbcClient;

    public JdbcUserCredentialsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<UserCredentials> findActiveByEmail(String email) {
        return jdbcClient.sql("SELECT * FROM rw_fn_login_lookup(:email)")
                .param("email", email)
                .query((rs, rowNum) -> new UserCredentials(
                        rs.getObject("id", java.util.UUID.class),
                        rs.getString("password_hash")))
                .optional();
    }

    @Override
    public UUID create(String email, String passwordHash, String fullName, String position) {
        return jdbcClient.sql("SELECT id FROM rw_fn_create_user(:email, :passwordHash, :fullName, :position)")
                .param("email", email)
                .param("passwordHash", passwordHash)
                .param("fullName", fullName)
                .param("position", position)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .single();
    }
}