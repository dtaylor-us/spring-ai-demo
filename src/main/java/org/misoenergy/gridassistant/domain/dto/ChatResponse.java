package org.misoenergy.gridassistant.domain.dto;

import java.util.List;

public record ChatResponse(
        String reply,
        List<ToolInvocation> toolInvocations,
        List<String> ragContextSnippets,
        long totalLatencyMs,
        String correlationId
) {}
