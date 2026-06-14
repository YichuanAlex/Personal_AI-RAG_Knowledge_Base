package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;

import java.util.List;

/** Skill 加权评分 — token 级匹配 + priority/category/tag bonus */
public final class L4SkillSearchScorer implements L4Scorer {

    private static final double W_PRIORITY = 0.5;
    private static final double BONUS_CATEGORY = 1.0;
    private static final double BONUS_TAG = 1.0;

    private final L4WeightedFieldScorer fieldScorer = L4WeightedFieldScorer.builder()
            .mapField("name", 3.0)
            .mapField("tags", 2.5)
            .mapField("description", 1.5)
            .build();

    private final String categoryFilter;
    private final List<String> tagFilters;

    public L4SkillSearchScorer(String categoryFilter, List<String> tagFilters) {
        this.categoryFilter = categoryFilter;
        this.tagFilters = tagFilters != null ? tagFilters : List.of();
    }

    @Override
    public double score(SearchDocument document, String query, List<String> tokens) {
        if (document == null) {
            return 0;
        }
        double score = fieldScorer.score(document, query, tokens);
        var fields = document.getFields();
        if (fields == null) {
            return score;
        }
        try {
            int priority = Integer.parseInt(fields.getOrDefault("priority", "50"));
            score += (priority / 100.0) * W_PRIORITY;
        } catch (NumberFormatException ignored) {
            // skip
        }
        String category = fields.get("category");
        if (categoryFilter != null && category != null
                && category.equalsIgnoreCase(categoryFilter)) {
            score += BONUS_CATEGORY;
        }
        if (!tagFilters.isEmpty()) {
            String tagsField = fields.getOrDefault("tags", "").toLowerCase();
            for (String tf : tagFilters) {
                if (tagsField.contains(tf.toLowerCase())) {
                    score += BONUS_TAG;
                }
            }
        }
        return score;
    }
}
