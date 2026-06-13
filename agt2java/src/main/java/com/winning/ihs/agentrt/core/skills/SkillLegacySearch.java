package com.winning.ihs.agentrt.core.skills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Skill 旧检索 — bench 对比用 */
public final class SkillLegacySearch {

    private static final double W_NAME = 3.0;
    private static final double W_TAGS = 2.5;
    private static final double W_DESC = 1.5;
    private static final double W_PRIORITY = 0.5;
    private static final double BONUS_CATEGORY = 1.0;
    private static final double BONUS_TAG = 1.0;

    private SkillLegacySearch() {}

    public static SkillSearchUtil.SearchResult execute(List<SkillInfo> skills, String query,
                                                       String category, List<String> tags, int topK) {
        if (skills == null || skills.isEmpty()) {
            return new SkillSearchUtil.SearchResult(Collections.emptyList(), Collections.emptyMap());
        }
        String q = query != null ? query.toLowerCase() : "";
        List<String> tagFilters = tags != null
                ? tags.stream().map(String::toLowerCase).collect(Collectors.toList())
                : Collections.emptyList();

        Map<String, Double> scores = new HashMap<>();
        List<SkillInfo> matched = new ArrayList<>();

        for (SkillInfo skill : skills) {
            if (category != null) {
                String cat = skill.getMetadata().getCategory();
                if (cat == null || !cat.equalsIgnoreCase(category)) {
                    continue;
                }
            }
            if (!tagFilters.isEmpty()) {
                boolean hasIntersection = skill.getMetadata().getTags().stream()
                        .anyMatch(t -> tagFilters.stream().anyMatch(f -> t.equalsIgnoreCase(f)));
                if (!hasIntersection) {
                    continue;
                }
            }
            double score = computeScore(skill, q, category, tagFilters);
            if (score > 0) {
                scores.put(skill.getName(), score);
                matched.add(skill);
            }
        }

        matched.sort((a, b) -> Double.compare(
                scores.getOrDefault(b.getName(), 0.0),
                scores.getOrDefault(a.getName(), 0.0)));

        if (topK > 0 && matched.size() > topK) {
            matched = matched.subList(0, topK);
        }
        return new SkillSearchUtil.SearchResult(matched, scores);
    }

    private static double computeScore(SkillInfo skill, String query, String categoryFilter,
                                       List<String> tagFilters) {
        double score = 0.0;
        SkillMetadata meta = skill.getMetadata();

        if (!query.isEmpty()) {
            String nameLower = skill.getName().toLowerCase();
            String descLower = skill.getDescription() != null ? skill.getDescription().toLowerCase() : "";
            List<String> tagLower = meta.getTags().stream()
                    .map(String::toLowerCase).collect(Collectors.toList());

            if (nameLower.contains(query)) {
                score += W_NAME;
            }
            if (tagLower.stream().anyMatch(t -> t.contains(query))) {
                score += W_TAGS;
            }
            if (descLower.contains(query)) {
                score += W_DESC;
            }
        }

        score += (meta.getPriority() / 100.0) * W_PRIORITY;

        if (categoryFilter != null && meta.getCategory() != null
                && meta.getCategory().equalsIgnoreCase(categoryFilter)) {
            score += BONUS_CATEGORY;
        }

        if (!tagFilters.isEmpty() && !meta.getTags().isEmpty()) {
            for (String tf : tagFilters) {
                if (meta.getTags().stream().anyMatch(t -> t.equalsIgnoreCase(tf))) {
                    score += BONUS_TAG;
                }
            }
        }
        return score;
    }
}
