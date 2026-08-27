package com.riwi.messaging.domain.auth;

import java.util.UUID;

public record UserCredentials(UUID id, String passwordHash) {
}