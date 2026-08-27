package com.riwi.messaging.infrastructure.realtime;

import com.riwi.messaging.infrastructure.security.JwtTokenProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class StompAuthenticationInterceptor implements ChannelInterceptor {

    private final JwtTokenProvider tokenProvider;

    public StompAuthenticationInterceptor(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authorization = accessor.getFirstNativeHeader("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new IllegalArgumentException("STOMP CONNECT requires a bearer token");
            }
            accessor.setUser(tokenProvider.extractUserId(authorization.substring(7).trim())
                    .map(userId -> new UsernamePasswordAuthenticationToken(
                            userId.toString(), null, List.of()))
                    .orElseThrow(() -> new IllegalArgumentException("Invalid bearer token")));
        }
        return message;
    }
}