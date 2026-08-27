package com.riwi.messaging.domain.user;

import java.time.Instant;
import java.util.UUID;

public record UserSummary(UUID id, String email, String fullName, String position, Instant createdAt) {
}
