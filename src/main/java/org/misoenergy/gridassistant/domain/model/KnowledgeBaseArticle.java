package org.misoenergy.gridassistant.domain.model;

public record KnowledgeBaseArticle(
        String id,
        String title,
        String content,
        String category,
        double relevanceScore
) {}
