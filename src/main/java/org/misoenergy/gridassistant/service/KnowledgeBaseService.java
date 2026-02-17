package org.misoenergy.gridassistant.service;

import org.misoenergy.gridassistant.domain.model.KnowledgeBaseArticle;
import org.misoenergy.gridassistant.vectorstore.InMemoryVectorStore;
import org.misoenergy.gridassistant.vectorstore.VectorDocument;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);
    private final InMemoryVectorStore vectorStore;
    private final Timer timer;
    private final int defaultTopK;
    private final double similarityThreshold;

    public KnowledgeBaseService(
            InMemoryVectorStore vectorStore,
            MeterRegistry registry,
            @Value("${grid-assistant.rag.top-k:3}") int defaultTopK,
            @Value("${grid-assistant.rag.similarity-threshold:0.15}") double similarityThreshold) {
        this.vectorStore = vectorStore;
        this.defaultTopK = defaultTopK;
        this.similarityThreshold = similarityThreshold;
        this.timer = Timer.builder("grid.tool.knowledge_base").register(registry);
    }

    public List<KnowledgeBaseArticle> search(String query) {
        return search(query, defaultTopK);
    }

    public List<KnowledgeBaseArticle> search(String query, int topK) {
        return timer.record(() -> {
            log.info("[cid={}] KB search query='{}'", MDC.get("correlationId"), query);
            double[] q = vectorStore.computeEmbedding(query);
            return vectorStore.getDocuments().stream()
                    .map(doc -> new KnowledgeBaseArticle(
                            doc.id(),
                            doc.title(),
                            doc.content(),
                            doc.category(),
                            InMemoryVectorStore.cosine(q, doc.embedding())
                    ))
                    .filter(a -> a.relevanceScore() >= similarityThreshold)
                    .sorted(Comparator.comparingDouble(KnowledgeBaseArticle::relevanceScore).reversed())
                    .limit(topK)
                    .collect(Collectors.toList());
        });
    }
}
