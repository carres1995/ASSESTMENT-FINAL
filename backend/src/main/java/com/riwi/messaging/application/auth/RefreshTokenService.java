package com.riwi.messaging.application.auth;

import com.riwi.messaging.domain.auth.RefreshToken;
import com.riwi.messaging.domain.auth.RefreshTokenRepository;
import com.riwi.messaging.infrastructure.security.JwtTokenProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

public interface RefreshTokenService {

    TokenPair issue(UUID userId);

    TokenPair rotate(String rawToken);

    record TokenPair(UUID userId, String accessToken, String refreshToken) {
    }

    @Service
    class ServiceImpl implements RefreshTokenService {

        private final RefreshTokenRepository refreshTokenRepository;
        private final JwtTokenProvider tokenProvider;
        private final Duration refreshTokenTtl;
        private final SecureRandom secureRandom = new SecureRandom();

        public ServiceImpl(
                RefreshTokenRepository refreshTokenRepository,
                JwtTokenProvider tokenProvider,
                @Value("${app.jwt.refresh-token-ttl}") Duration refreshTokenTtl) {
            this.refreshTokenRepository = refreshTokenRepository;
            this.tokenProvider = tokenProvider;
            this.refreshTokenTtl = refreshTokenTtl;
        }

        @Override
        @Transactional
        public TokenPair issue(UUID userId) {
            String rawToken = newRawToken();
            refreshTokenRepository.save(
                    userId, hash(rawToken), Instant.now().plus(refreshTokenTtl), null);
            return new TokenPair(userId, tokenProvider.issueAccessToken(userId), rawToken);
        }

        @Override
        @Transactional
        public TokenPair rotate(String rawToken) {
            if (rawToken == null || rawToken.isBlank()) {
                throw new InvalidCredentialsException();
            }

            Instant now = Instant.now();
            RefreshToken storedToken = refreshTokenRepository
                    .findUsableByHash(hash(rawToken), now)
                    .orElseThrow(InvalidCredentialsException::new);
            refreshTokenRepository.revoke(storedToken.id(), now);

            String replacement = newRawToken();
            refreshTokenRepository.save(
                    storedToken.userId(), hash(replacement), now.plus(refreshTokenTtl), storedToken.id());
            return new TokenPair(
                    storedToken.userId(), tokenProvider.issueAccessToken(storedToken.userId()), replacement);
        }

        private String newRawToken() {
            byte[] bytes = new byte[32];
            secureRandom.nextBytes(bytes);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }

        private String hash(String rawToken) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(rawToken.getBytes(StandardCharsets.UTF_8));
                return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException("SHA-256 is not available", exception);
            }
        }
    }
}