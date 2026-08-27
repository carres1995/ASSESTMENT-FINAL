package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.message.MessageUseCase;
import com.riwi.messaging.domain.message.Message;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/channels/{channelId}/messages")
public class MessageController {

    private final MessageUseCase messageUseCase;
    private final SimpMessagingTemplate messagingTemplate;

    public MessageController(MessageUseCase messageUseCase, SimpMessagingTemplate messagingTemplate) {
        this.messageUseCase = messageUseCase;
        this.messagingTemplate = messagingTemplate;
    }

    @GetMapping
    public List<Message> history(
            Authentication authentication,
            @PathVariable UUID channelId,
            @RequestParam(required = false) Instant cursorCreatedAt,
            @RequestParam(required = false) UUID cursorId,
            @RequestParam(defaultValue = "50") int limit) {
        return messageUseCase.history(
                UUID.fromString(authentication.getName()), channelId, cursorCreatedAt, cursorId, limit);
    }

    @PostMapping
    public Message send(
            Authentication authentication,
            @PathVariable UUID channelId,
            @RequestBody SendMessageRequest request) {
        Message message = messageUseCase.send(
                UUID.fromString(authentication.getName()), channelId, request.content());
        messagingTemplate.convertAndSend("/topic/channel/" + channelId, MessageEvent.sent(message));
        return message;
    }

    @PatchMapping("/{messageId}")
    public Message edit(
            Authentication authentication,
            @PathVariable UUID channelId,
            @PathVariable UUID messageId,
            @RequestBody SendMessageRequest request) {
        Message message = messageUseCase.edit(
                UUID.fromString(authentication.getName()), messageId, request.content());
        messagingTemplate.convertAndSend("/topic/channel/" + channelId, MessageEvent.edited(message));
        return message;
    }

    @DeleteMapping("/{messageId}")
    public void delete(
            Authentication authentication, @PathVariable UUID channelId, @PathVariable UUID messageId) {
        messageUseCase.delete(UUID.fromString(authentication.getName()), messageId);
        messagingTemplate.convertAndSend("/topic/channel/" + channelId, MessageEvent.deleted(channelId, messageId));
    }

    public record SendMessageRequest(String content) {
    }
}