package org.misoenergy.gridassistant.domain.dto;

public record ToolInvocation(
        String toolName,
        String arguments,
        String result,
        long latencyMs
) {}
