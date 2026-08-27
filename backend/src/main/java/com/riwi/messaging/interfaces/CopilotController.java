package com.riwi.messaging.interfaces;

import com.riwi.messaging.application.copilot.AskCopilotUseCase;
import com.riwi.messaging.application.copilot.CopilotResult;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/copilot")
public class CopilotController {

    private final AskCopilotUseCase askCopilotUseCase;

    public CopilotController(AskCopilotUseCase askCopilotUseCase) {
        this.askCopilotUseCase = askCopilotUseCase;
    }

    @PostMapping("/ask")
    public CopilotResult ask(Authentication authentication, @RequestBody AskRequest request) {
        return askCopilotUseCase.ask(UUID.fromString(authentication.getName()), request.query());
    }

    public record AskRequest(String query) {
    }
}