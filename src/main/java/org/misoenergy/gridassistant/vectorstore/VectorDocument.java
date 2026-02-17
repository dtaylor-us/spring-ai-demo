package org.misoenergy.gridassistant.vectorstore;

public record VectorDocument(
        String id,
        String title,
        String content,
        String category,
        double[] embedding
) {}
