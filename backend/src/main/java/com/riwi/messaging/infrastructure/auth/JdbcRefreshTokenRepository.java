package com.riwi.messaging.infrastructure.auth;

import com.riwi.messaging.domain.auth.RefreshToken;
import com.riwi.messaging.domain.auth.RefreshTokenRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcRefreshTokenRepository implements RefreshTokenRepository {

    private final JdbcClient jdbcClient;

    public JdbcRefreshTokenRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<RefreshToken> findUsableByHash(String tokenHash, Instant now) {
        return jdbcClient.sql("SELECT * FROM rw_fn_find_usable_refresh_token(:tokenHash, :now)")
                .param("tokenHash", tokenHash)
                .param("now", Timestamp.from(now))
                .query((rs, rowNum) -> new RefreshToken(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class)))
                .optional();
    }

    @Override
    public void revoke(UUID tokenId, Instant revokedAt) {
        jdbcClient.sql("SELECT rw_fn_revoke_refresh_token(:tokenId, :revokedAt)")
                .param("tokenId", tokenId)
                .param("revokedAt", Timestamp.from(revokedAt))
                .query((rs, rowNum) -> rs.getObject(1))
                .list();
    }

    @Override
    public UUID save(UUID userId, String tokenHash, Instant expiresAt, UUID rotatedFromId) {
        return jdbcClient.sql("SELECT rw_fn_save_refresh_token(:userId, :tokenHash, :expiresAt, :rotatedFromId)")
                .param("userId", userId)
                .param("tokenHash", tokenHash)
                .param("expiresAt", Timestamp.from(expiresAt))
                .param("rotatedFromId", rotatedFromId)
                .query(UUID.class)
                .single();
    }
}