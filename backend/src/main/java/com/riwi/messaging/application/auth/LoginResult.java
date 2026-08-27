package com.riwi.messaging.application.auth;

import java.util.UUID;

public record LoginResult(UUID userId, String accessToken, String refreshToken) {
}