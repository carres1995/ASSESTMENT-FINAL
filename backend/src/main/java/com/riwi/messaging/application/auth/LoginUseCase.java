package com.riwi.messaging.application.auth;

import com.riwi.messaging.domain.auth.UserCredentials;
import com.riwi.messaging.domain.auth.UserCredentialsRepository;
import com.riwi.messaging.infrastructure.security.JwtTokenProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

public interface LoginUseCase {

    LoginResult login(String email, String password);

    @Service
    class ServiceImpl implements LoginUseCase {

        private final UserCredentialsRepository credentialsRepository;
        private final PasswordEncoder passwordEncoder;
        private final JwtTokenProvider tokenProvider;
        private final RefreshTokenService refreshTokenService;

        public ServiceImpl(
                UserCredentialsRepository credentialsRepository,
                PasswordEncoder passwordEncoder,
                JwtTokenProvider tokenProvider,
                RefreshTokenService refreshTokenService) {
            this.credentialsRepository = credentialsRepository;
            this.passwordEncoder = passwordEncoder;
            this.tokenProvider = tokenProvider;
            this.refreshTokenService = refreshTokenService;
        }

        @Override
        public LoginResult login(String email, String password) {
            if (email == null || password == null) {
                throw new InvalidCredentialsException();
            }

            UserCredentials credentials = credentialsRepository.findActiveByEmail(email.trim())
                    .filter(user -> passwordEncoder.matches(password, user.passwordHash()))
                    .orElseThrow(InvalidCredentialsException::new);

            RefreshTokenService.TokenPair tokenPair = refreshTokenService.issue(credentials.id());
            return new LoginResult(credentials.id(), tokenPair.accessToken(), tokenPair.refreshToken());
        }
    }
}