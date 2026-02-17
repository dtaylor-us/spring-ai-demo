package org.misoenergy.gridassistant.controller;

import org.misoenergy.gridassistant.ai.LlmService;
import org.misoenergy.gridassistant.domain.dto.ChatRequest;
import org.misoenergy.gridassistant.domain.dto.ChatResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai")
public class AiChatController {

    private final LlmService llmService;

    public AiChatController(LlmService llmService) {
        this.llmService = llmService;
    }

    @PostMapping("/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        return llmService.chat(request);
    }
}
