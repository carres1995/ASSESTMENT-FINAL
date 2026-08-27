package com.riwi.messaging.interfaces;

import com.riwi.messaging.domain.message.Message;

import java.util.UUID;

/**
 * Broadcast on /topic/channel/{channelId} after a REST send/edit/delete
 * succeeds, so every connected client sees the change live (contexto.md:
 * "la mensajería debe funcionar en tiempo real") without polling.
 */
public record MessageEvent(String type, Message message, UUID channelId, UUID messageId) {

    public static MessageEvent sent(Message message) {
        return new MessageEvent("SENT", message, message.channelId(), message.id());
    }

    public static MessageEvent edited(Message message) {
        return new MessageEvent("EDITED", message, message.channelId(), message.id());
    }

    public static MessageEvent deleted(UUID channelId, UUID messageId) {
        return new MessageEvent("DELETED", null, channelId, messageId);
    }
}
