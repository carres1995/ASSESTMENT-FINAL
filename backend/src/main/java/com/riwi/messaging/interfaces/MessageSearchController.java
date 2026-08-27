package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.message.MessageUseCase;
import com.riwi.messaging.domain.message.MessageSearchResult;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/messages")
public class MessageSearchController {

    private final MessageUseCase messageUseCase;

    public MessageSearchController(MessageUseCase messageUseCase) {
        this.messageUseCase = messageUseCase;
    }

    @GetMapping("/search")
    public List<MessageSearchResult> search(
            Authentication authentication,
            @RequestParam String q,
            @RequestParam(required = false) Instant cursorCreatedAt,
            @RequestParam(required = false) UUID cursorId,
            @RequestParam(defaultValue = "50") int limit) {
        return messageUseCase.search(
                UUID.fromString(authentication.getName()), q, cursorCreatedAt, cursorId, limit);
    }
}