package com.riwi.messaging.domain.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository {

    Optional<RefreshToken> findUsableByHash(String tokenHash, Instant now);

    void revoke(UUID tokenId, Instant revokedAt);

    UUID save(UUID userId, String tokenHash, Instant expiresAt, UUID rotatedFromId);
}