package com.riwi.messaging.domain.auth;

import java.util.UUID;

public record RefreshToken(UUID id, UUID userId) {
}