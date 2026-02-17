package org.misoenergy.gridassistant.vectorstore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * In-memory vector store backed by deterministic embeddings.
 * Loads KB articles from classpath knowledge-base/*.txt files.
 * Each article gets a deterministic 16-dim embedding derived from its content hash.
 */
public class InMemoryVectorStore {

    private static final Logger log = LoggerFactory.getLogger(InMemoryVectorStore.class);
    private final List<VectorDocument> docs = new ArrayList<>();

    public InMemoryVectorStore() {
        loadFromResources();
    }

    private void loadFromResources() {
        String[] files = new String[]{
                "miso-operations.txt",
                "outage-procedures.txt",
                "congestion-management.txt",
                "lmp-pricing-guide.txt"
        };
        for (String f : files) {
            KnowledgeFromResource k = readArticleFromResource("knowledge-base/" + f);
            if (k != null) {
                docs.add(new VectorDocument(
                        k.id(), k.title(), k.content(), k.category(), deterministicEmbedding(k.content())
                ));
                log.info("Loaded KB article: {} ({})", k.title(), k.category());
            } else {
                log.warn("Failed to load KB article from: {}", f);
            }
        }
        if (docs.isEmpty()) {
            log.warn("No KB articles loaded from resources, adding fallback");
            docs.add(new VectorDocument(
                    "KB-001", "MISO Operations",
                    "Overview of real-time operations, market operations, and reliability coordination.",
                    "Operations", deterministicEmbedding("Overview miso operations")
            ));
        }
    }

    private KnowledgeFromResource readArticleFromResource(String path) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            if (is == null) return null;
            String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);

            String title = "Unknown";
            String category = "General";
            StringBuilder body = new StringBuilder();

            for (String line : content.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.toLowerCase(Locale.ROOT).startsWith("title:")) {
                    title = trimmed.substring(6).trim();
                } else if (trimmed.toLowerCase(Locale.ROOT).startsWith("category:")) {
                    category = trimmed.substring(9).trim();
                } else {
                    body.append(line).append("\n");
                }
            }

            String id = path.substring(path.lastIndexOf('/') + 1)
                    .replace(".txt", "")
                    .toUpperCase(Locale.ROOT)
                    .replace("-", "_");

            return new KnowledgeFromResource(id, title, body.toString().trim(), category);
        } catch (Exception e) {
            log.error("Error reading KB article from: {}", path, e);
            return null;
        }
    }

    private record KnowledgeFromResource(String id, String title, String content, String category) {}

    public List<VectorDocument> getDocuments() {
        return Collections.unmodifiableList(docs);
    }

    /**
     * Deterministic embedding: simple hash-based vector of length 16.
     * This provides consistent results for demo/testing purposes.
     */
    public double[] deterministicEmbedding(String text) {
        double[] vec = new double[16];
        int h = text.hashCode();
        for (int i = 0; i < vec.length; i++) {
            vec[i] = (double) ((h >> (i * 3)) & 0x7F) / 127.0;
        }
        return vec;
    }

    /**
     * Compute embedding for a query (same deterministic function).
     */
    public double[] computeEmbedding(String text) {
        return deterministicEmbedding(text);
    }

    /**
     * Cosine similarity between two vectors.
     */
    public static double cosine(double[] a, double[] b) {
        double dot = 0, na = 0, nb = 0;
        int len = Math.min(a.length, b.length);
        for (int i = 0; i < len; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
