package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.message.MessageUseCase;
import com.riwi.messaging.domain.message.Message;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

import java.util.UUID;

@Controller
public class RealtimeMessageController {

    private final MessageUseCase messageUseCase;

    public RealtimeMessageController(MessageUseCase messageUseCase) {
        this.messageUseCase = messageUseCase;
    }

    @MessageMapping("/messages.send")
    @SendTo("/topic/messages")
    public Message send(SendRealtimeMessage request, SimpMessageHeaderAccessor headers) {
        if (headers.getUser() == null) {
            throw new IllegalArgumentException("Authenticated STOMP session required");
        }
        UUID userId = UUID.fromString(headers.getUser().getName());
        return messageUseCase.send(userId, request.channelId(), request.content());
    }

    public record SendRealtimeMessage(UUID channelId, String content) {
    }
}