package org.misoenergy.gridassistant.ai;

import org.misoenergy.gridassistant.vectorstore.InMemoryVectorStore;
import org.misoenergy.gridassistant.vectorstore.VectorDocument;

import java.util.List;
import java.util.stream.Collectors;

/**
 * RAG service that retrieves top-K relevant documents from the vector store.
 */
public class RagService {

    private final InMemoryVectorStore vectorStore;

    public RagService(InMemoryVectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public List<VectorDocument> topKDocs(String query, int topK) {
        double[] q = vectorStore.computeEmbedding(query);
        return vectorStore.getDocuments().stream()
                .sorted((a, b) -> Double.compare(
                        InMemoryVectorStore.cosine(q, b.embedding()),
                        InMemoryVectorStore.cosine(q, a.embedding())))
                .limit(topK)
                .collect(Collectors.toList());
    }
}
