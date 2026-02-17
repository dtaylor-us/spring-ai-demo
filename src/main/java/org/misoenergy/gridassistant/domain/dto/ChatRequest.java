package org.misoenergy.gridassistant.domain.dto;

import jakarta.validation.constraints.NotBlank;

public record ChatRequest(
        @NotBlank(message = "Message must not be blank")
        String message,
        String sessionId
) {}
