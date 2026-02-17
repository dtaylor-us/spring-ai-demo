package org.misoenergy.gridassistant.config;

import org.misoenergy.gridassistant.ai.GridToolRegistry;
import org.misoenergy.gridassistant.ai.GridTools;
import org.misoenergy.gridassistant.ai.LlmService;
import org.misoenergy.gridassistant.ai.MockLlmService;
import org.misoenergy.gridassistant.ai.OpenAiLlmService;
import org.misoenergy.gridassistant.ai.RagService;
import org.misoenergy.gridassistant.service.CongestionService;
import org.misoenergy.gridassistant.service.KnowledgeBaseService;
import org.misoenergy.gridassistant.service.LmpPricingService;
import org.misoenergy.gridassistant.service.LoadForecastService;
import org.misoenergy.gridassistant.service.OutageService;
import org.misoenergy.gridassistant.vectorstore.InMemoryVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    public InMemoryVectorStore inMemoryVectorStore() {
        return new InMemoryVectorStore();
    }

    @Bean
    public GridToolRegistry toolRegistry(
            LmpPricingService lmpPricingService,
            LoadForecastService loadForecastService,
            OutageService outageService,
            CongestionService congestionService,
            KnowledgeBaseService knowledgeBaseService) {

        GridTools tools = new GridTools(
                lmpPricingService,
                loadForecastService,
                outageService,
                congestionService,
                knowledgeBaseService
        );

        Map<String, GridToolRegistry.ToolInvoker> map = Map.of(
                "getCurrentPrices", args -> tools.getCurrentPrices(args),
                "getForecasts", args -> tools.getForecasts(args),
                "getOutages", args -> tools.getOutages(),
                "getCongestionAlerts", args -> tools.getCongestionAlerts(),
                "searchKB", args -> tools.searchKB(args),
                "summarizeAndSuggestActions", args -> tools.summarizeActions(args)
        );

        return new GridToolRegistry(map);
    }

    @Bean
    public LlmService llmService(
            GridToolRegistry registry,
            InMemoryVectorStore vectorStore,
            @Value("${grid-assistant.llm.provider:mock}") String provider,
            @Value("${grid-assistant.llm.openai-base-url:https://api.openai.com}") String openaiBaseUrl,
            @Value("${grid-assistant.llm.openai-model:gpt-4o}") String openaiModel,
            @Value("${grid-assistant.llm.openai-api-key:}") String openaiApiKey,
            @Value("${grid-assistant.llm.temperature:0.3}") double temperature,
            @Value("${grid-assistant.llm.max-tokens:4096}") int maxTokens) {

        log.info("Configuring LLM provider: {}", provider);

        if ("openai".equalsIgnoreCase(provider) && openaiApiKey != null && !openaiApiKey.isBlank()) {
            log.info("Using OpenAI LLM provider with model: {}", openaiModel);
            return new OpenAiLlmService(
                    openaiBaseUrl,
                    openaiModel,
                    temperature,
                    maxTokens,
                    vectorStore,
                    registry,
                    openaiApiKey
            );
        }

        log.info("Using Mock LLM provider (keyword-based orchestration)");
        return new MockLlmService(registry);
    }

    @Bean
    public RagService ragService(InMemoryVectorStore vectorStore) {
        return new RagService(vectorStore);
    }
}
