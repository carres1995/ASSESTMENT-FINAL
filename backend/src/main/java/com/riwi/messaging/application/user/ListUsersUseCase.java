package com.riwi.messaging.application.user;

import com.riwi.messaging.domain.user.UserDirectoryRepository;
import com.riwi.messaging.domain.user.UserSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ListUsersUseCase {

    List<UserSummary> list(UUID callerId, Instant cursorCreatedAt, UUID cursorId, int limit);

    @Service
    class ServiceImpl implements ListUsersUseCase {

        private final UserDirectoryRepository userDirectoryRepository;

        public ServiceImpl(UserDirectoryRepository userDirectoryRepository) {
            this.userDirectoryRepository = userDirectoryRepository;
        }

        @Override
        @Transactional(readOnly = true)
        public List<UserSummary> list(UUID callerId, Instant cursorCreatedAt, UUID cursorId, int limit) {
            int safeLimit = Math.min(Math.max(limit, 1), 100);
            return userDirectoryRepository.list(cursorCreatedAt, cursorId, safeLimit).stream()
                    .filter(user -> !user.id().equals(callerId))
                    .toList();
        }
    }
}
