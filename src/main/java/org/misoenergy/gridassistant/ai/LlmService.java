package org.misoenergy.gridassistant.ai;

import org.misoenergy.gridassistant.domain.dto.ChatRequest;
import org.misoenergy.gridassistant.domain.dto.ChatResponse;

public interface LlmService {
    ChatResponse chat(ChatRequest request);
}
