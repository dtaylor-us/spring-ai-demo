package org.misoenergy.gridassistant.ai;

import org.misoenergy.gridassistant.domain.dto.ChatRequest;
import org.misoenergy.gridassistant.domain.dto.ChatResponse;
import org.slf4j.MDC;

import java.util.UUID;

/**
 * Mock LLM service that uses keyword-based orchestration for demo/testing.
 */
public class MockLlmService implements LlmService {

    private final LlmOrchestrator orchestrator;

    public MockLlmService(GridToolRegistry registry) {
        this.orchestrator = new LlmOrchestrator(registry);
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        MDC.put("correlationId", UUID.randomUUID().toString());
        try {
            return orchestrator.process(request);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
