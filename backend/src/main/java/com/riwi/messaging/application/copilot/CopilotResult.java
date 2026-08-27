package com.riwi.messaging.application.copilot;

import java.util.List;
import java.util.UUID;

public record CopilotResult(String answer, List<Citation> citations) {

    public record Citation(UUID messageId, UUID channelId, String channelName, String senderName) {
    }
}