package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.user.ListUsersUseCase;
import com.riwi.messaging.domain.user.UserSummary;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final ListUsersUseCase listUsersUseCase;

    public UserController(ListUsersUseCase listUsersUseCase) {
        this.listUsersUseCase = listUsersUseCase;
    }

    @GetMapping
    public List<UserSummary> list(
            Authentication authentication,
            @RequestParam(required = false) Instant cursorCreatedAt,
            @RequestParam(required = false) UUID cursorId,
            @RequestParam(defaultValue = "50") int limit) {
        return listUsersUseCase.list(
                UUID.fromString(authentication.getName()), cursorCreatedAt, cursorId, limit);
    }
}
