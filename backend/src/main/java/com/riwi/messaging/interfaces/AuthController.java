package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.auth.InvalidCredentialsException;
import com.riwi.messaging.application.auth.LoginResult;
import com.riwi.messaging.application.auth.LoginUseCase;
import com.riwi.messaging.application.auth.RefreshTokenService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final LoginUseCase loginUseCase;
    private final RefreshTokenService refreshTokenService;

    public AuthController(LoginUseCase loginUseCase, RefreshTokenService refreshTokenService) {
        this.loginUseCase = loginUseCase;
        this.refreshTokenService = refreshTokenService;
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        try {
            LoginResult result = loginUseCase.login(request.email(), request.password());
            return new LoginResponse(result.userId(), result.accessToken(), result.refreshToken());
        } catch (InvalidCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, exception.getMessage());
        }
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(@RequestBody RefreshRequest request) {
        try {
            RefreshTokenService.TokenPair result = refreshTokenService.rotate(request.refreshToken());
            return new LoginResponse(result.userId(), result.accessToken(), result.refreshToken());
        } catch (InvalidCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, exception.getMessage());
        }
    }

    public record LoginRequest(String email, String password) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    public record LoginResponse(UUID userId, String accessToken, String refreshToken) {
    }
}