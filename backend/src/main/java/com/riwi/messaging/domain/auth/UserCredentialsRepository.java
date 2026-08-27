package com.riwi.messaging.domain.auth;

import java.util.Optional;
import java.util.UUID;

public interface UserCredentialsRepository {

    Optional<UserCredentials> findActiveByEmail(String email);

    UUID create(String email, String passwordHash, String fullName, String position);
}