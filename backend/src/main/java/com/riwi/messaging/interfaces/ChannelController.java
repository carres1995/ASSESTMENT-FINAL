package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.channel.AddChannelMemberUseCase;
import com.riwi.messaging.application.channel.ListConversationsUseCase;
import com.riwi.messaging.application.channel.StartDirectConversationUseCase;
import com.riwi.messaging.domain.channel.ChannelMembership;
import com.riwi.messaging.domain.channel.ChannelSummary;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/channels")
public class ChannelController {

    private final ListConversationsUseCase listConversationsUseCase;
    private final AddChannelMemberUseCase addChannelMemberUseCase;
    private final StartDirectConversationUseCase startDirectConversationUseCase;

    public ChannelController(
            ListConversationsUseCase listConversationsUseCase,
            AddChannelMemberUseCase addChannelMemberUseCase,
            StartDirectConversationUseCase startDirectConversationUseCase) {
        this.listConversationsUseCase = listConversationsUseCase;
        this.addChannelMemberUseCase = addChannelMemberUseCase;
        this.startDirectConversationUseCase = startDirectConversationUseCase;
    }

    @GetMapping
    public List<ChannelSummary> list(Authentication authentication) {
        return listConversationsUseCase.list(UUID.fromString(authentication.getName()));
    }

    @PostMapping("/{channelId}/members")
    public ChannelMembership addMember(
            Authentication authentication,
            @PathVariable UUID channelId,
            @RequestBody AddMemberRequest request) {
        return addChannelMemberUseCase.addMember(
                channelId, UUID.fromString(authentication.getName()), request.userId());
    }

    @PostMapping("/direct")
    public StartDirectConversationUseCase.DirectConversationResult startDirect(
            Authentication authentication, @RequestBody StartDirectRequest request) {
        return startDirectConversationUseCase.start(
                UUID.fromString(authentication.getName()), request.peerUserId());
    }

    public record AddMemberRequest(UUID userId) {
    }

    public record StartDirectRequest(UUID peerUserId) {
    }
}