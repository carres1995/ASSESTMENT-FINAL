package com.riwi.messaging.domain.user;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserDirectoryRepository {

    List<UserSummary> list(Instant cursorCreatedAt, UUID cursorId, int limit);

    Optional<UserSummary> findById(UUID id);
}
