package org.misoenergy.gridassistant.ai;

import org.misoenergy.gridassistant.domain.dto.ChatRequest;
import org.misoenergy.gridassistant.domain.dto.ChatResponse;
import org.misoenergy.gridassistant.domain.dto.ToolInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Simple orchestrator that decides which tools to call based on user message keywords.
 * Used by both MockLlmService and as a fallback for OpenAiLlmService.
 */
public class LlmOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(LlmOrchestrator.class);
    private final GridToolRegistry toolRegistry;

    public LlmOrchestrator(GridToolRegistry toolRegistry) {
        this.toolRegistry = toolRegistry;
    }

    public ChatResponse process(ChatRequest request) {
        String correlationId = MDC.get("correlationId");
        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
            MDC.put("correlationId", correlationId);
        }

        long startTime = System.currentTimeMillis();
        String msg = request.message().toLowerCase();
        List<ToolInvocation> trace = new ArrayList<>();
        StringBuilder reply = new StringBuilder();

        if (msg.contains("price") || msg.contains("lmp") || msg.contains("cost")) {
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("getCurrentPrices").invoke("all");
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("getCurrentPrices", "region=all", res.toString(), toolLatency));
            reply.append("Current LMP prices:\n").append(res).append("\n\n");
        }
        if (msg.contains("forecast") || msg.contains("load") || msg.contains("demand")) {
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("getForecasts").invoke("all");
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("getForecasts", "region=all", res.toString(), toolLatency));
            reply.append("Load forecasts:\n").append(res).append("\n\n");
        }
        if (msg.contains("outage") || msg.contains("failure") || msg.contains("trip")) {
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("getOutages").invoke(null);
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("getOutages", "none", res.toString(), toolLatency));
            reply.append("Current outages:\n").append(res).append("\n\n");
        }
        if (msg.contains("congestion") || msg.contains("constraint") || msg.contains("shadow")) {
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("getCongestionAlerts").invoke(null);
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("getCongestionAlerts", "none", res.toString(), toolLatency));
            reply.append("Congestion alerts:\n").append(res).append("\n\n");
        }
        if (msg.contains("knowledge") || msg.contains("procedure") || msg.contains("how to")
                || msg.contains("explain") || msg.contains("what is")) {
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("searchKB").invoke(request.message());
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("searchKB", "query=" + request.message(), res.toString(), toolLatency));
            reply.append("Knowledge base results:\n").append(res).append("\n\n");
        }

        if (trace.isEmpty()) {
            // Default: run a KB search and provide general help
            long toolStart = System.currentTimeMillis();
            Object res = toolRegistry.get("searchKB").invoke(request.message());
            long toolLatency = System.currentTimeMillis() - toolStart;
            trace.add(new ToolInvocation("searchKB", "query=" + request.message(), res.toString(), toolLatency));
            reply.append("I searched the knowledge base for your query. Here's what I found:\n").append(res).append("\n\n");
            reply.append("You can also ask about: prices, forecasts, outages, or congestion.\n");
        }

        List<String> ragSnippets = List.of("KB seed: miso operations", "lmp-pricing-guide");

        String summary = "Summary: " + request.message() + "\nTools called: " +
                trace.stream().map(ToolInvocation::toolName).collect(Collectors.joining(", "));
        reply.append(summary);

        long totalLatency = System.currentTimeMillis() - startTime;

        return new ChatResponse(reply.toString(), trace, ragSnippets, totalLatency, correlationId);
    }
}
