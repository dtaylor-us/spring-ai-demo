package org.misoenergy.gridassistant.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.misoenergy.gridassistant.domain.dto.ChatRequest;
import org.misoenergy.gridassistant.domain.dto.ChatResponse;
import org.misoenergy.gridassistant.domain.dto.ToolInvocation;
import org.misoenergy.gridassistant.vectorstore.InMemoryVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Real LLM path using OpenAI Chat Completions API via WebClient.
 * Sends a system prompt with tool descriptions and parses the response
 * for tool call JSON payloads embedded in the response text.
 */
public class OpenAiLlmService implements LlmService {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmService.class);
    private static final int MAX_RETRIES = 3;
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(2);

    private final WebClient webClient;
    private final String model;
    private final double temperature;
    private final int maxTokens;
    private final InMemoryVectorStore vectorStore;
    private final GridToolRegistry registry;
    private final LlmOrchestrator fallbackOrchestrator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OpenAiLlmService(
            String baseUrl,
            String model,
            double temperature,
            int maxTokens,
            InMemoryVectorStore vectorStore,
            GridToolRegistry registry,
            String apiKey) {
        this.model = model;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
        this.vectorStore = vectorStore;
        this.registry = registry;
        this.fallbackOrchestrator = new LlmOrchestrator(registry);
        this.webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(1024 * 1024))
                .build();
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        String correlationId = UUID.randomUUID().toString();
        MDC.put("correlationId", correlationId);
        long startTime = System.currentTimeMillis();

        try {
            log.info("[cid={}] OpenAI chat request: {}", correlationId, request.message());

            // Build RAG context from vector store
            double[] queryEmb = vectorStore.computeEmbedding(request.message());
            List<String> ragSnippets = new ArrayList<>();
            vectorStore.getDocuments().stream()
                    .sorted((a, b) -> Double.compare(
                            InMemoryVectorStore.cosine(queryEmb, b.embedding()),
                            InMemoryVectorStore.cosine(queryEmb, a.embedding())))
                    .limit(3)
                    .forEach(doc -> ragSnippets.add("[" + doc.title() + "] " + doc.content().substring(0, Math.min(200, doc.content().length()))));

            String ragContext = String.join("\n---\n", ragSnippets);

            String systemPrompt = """
                    You are GridOps Assistant, an AI assistant for MISO grid operators.
                    You help with real-time grid operations, LMP pricing, load forecasts, outages, and congestion management.
                    
                    Available tools you can call by including JSON in your response:
                    - getCurrentPrices(region): Get LMP prices for a region or "all"
                    - getForecasts(region): Get load forecasts for a region or "all"
                    - getOutages(): Get current outage information
                    - getCongestionAlerts(): Get current congestion alerts
                    - searchKB(query): Search the knowledge base
                    
                    To call a tool, include a line in your response like:
                    {"tool": "getCurrentPrices", "arguments": "all"}
                    
                    Relevant knowledge base context:
                    """ + ragContext + """
                    
                    Provide concise, actionable answers for grid operators.
                    """;

            // Build OpenAI API request
            ObjectNode requestBody = objectMapper.createObjectNode();
            requestBody.put("model", model);
            requestBody.put("temperature", temperature);
            requestBody.put("max_tokens", maxTokens);

            ArrayNode messages = requestBody.putArray("messages");

            ObjectNode systemMessage = messages.addObject();
            systemMessage.put("role", "system");
            systemMessage.put("content", systemPrompt);

            ObjectNode userMessage = messages.addObject();
            userMessage.put("role", "user");
            userMessage.put("content", request.message());

            String requestJson = objectMapper.writeValueAsString(requestBody);

            // Call OpenAI API with retry on 429/5xx
            String responseJson = webClient.post()
                    .uri("/v1/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(requestJson)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, resp -> {
                        if (resp.statusCode().value() == 429) {
                            return resp.bodyToMono(String.class)
                                    .flatMap(body -> {
                                        log.warn("[cid={}] OpenAI rate limited (429), will retry. Body: {}",
                                                correlationId, body.substring(0, Math.min(200, body.length())));
                                        return reactor.core.publisher.Mono.error(
                                                new WebClientResponseException(429, "Too Many Requests",
                                                        null, null, null));
                                    });
                        }
                        return resp.createException();
                    })
                    .bodyToMono(String.class)
                    .retryWhen(Retry.backoff(MAX_RETRIES, INITIAL_BACKOFF)
                            .filter(ex -> ex instanceof WebClientResponseException wce
                                    && (wce.getStatusCode().value() == 429
                                        || wce.getStatusCode().is5xxServerError()))
                            .doBeforeRetry(signal -> log.info("[cid={}] Retrying OpenAI call, attempt {}",
                                    correlationId, signal.totalRetries() + 1)))
                    .block();

            // Parse response
            JsonNode responseNode = objectMapper.readTree(responseJson);
            String llmText = responseNode
                    .path("choices").path(0)
                    .path("message").path("content")
                    .asText("No response from LLM");

            log.info("[cid={}] OpenAI response received, length={}", correlationId, llmText.length());

            // Parse for tool call JSON payloads and execute them
            List<ToolInvocation> toolInvocations = new ArrayList<>();
            StringBuilder finalReply = new StringBuilder();

            for (String line : llmText.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("{") && trimmed.contains("\"tool\"")) {
                    try {
                        JsonNode toolCall = objectMapper.readTree(trimmed);
                        String toolName = toolCall.path("tool").asText();
                        String args = toolCall.path("arguments").asText("");

                        GridToolRegistry.ToolInvoker invoker = registry.get(toolName);
                        if (invoker != null) {
                            long toolStart = System.currentTimeMillis();
                            Object result = invoker.invoke(args);
                            long toolLatency = System.currentTimeMillis() - toolStart;
                            toolInvocations.add(new ToolInvocation(toolName, args, result.toString(), toolLatency));
                            finalReply.append("[Tool: ").append(toolName).append("]\n").append(result).append("\n\n");
                        }
                    } catch (Exception e) {
                        log.debug("Line not a valid tool call: {}", trimmed);
                        finalReply.append(line).append("\n");
                    }
                } else {
                    finalReply.append(line).append("\n");
                }
            }

            long totalLatency = System.currentTimeMillis() - startTime;
            return new ChatResponse(finalReply.toString().trim(), toolInvocations, ragSnippets, totalLatency, correlationId);

        } catch (Exception e) {
            log.warn("[cid={}] OpenAI LLM call failed, falling back to mock orchestrator", correlationId, e);
            // Fallback to keyword-based orchestrator
            ChatResponse fallback = fallbackOrchestrator.process(request);
            long totalLatency = System.currentTimeMillis() - startTime;
            return new ChatResponse(
                    "[Fallback mode - OpenAI unavailable] " + fallback.reply(),
                    fallback.toolInvocations(),
                    fallback.ragContextSnippets(),
                    totalLatency,
                    correlationId
            );
        } finally {
            MDC.remove("correlationId");
        }
    }
}
