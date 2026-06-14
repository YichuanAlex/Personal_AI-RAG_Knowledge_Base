package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.IndexRecallMode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Skill find P-OPT 管道 */
public final class SkillFindSearch {

    private final String categoryFilter;
    private final List<String> tagFilters;
    private final List<SkillInfo> skills;
    private final List<SearchDocument> documents;
    private final Map<String, SkillInfo> skillByName;
    private final SearchEngine engine;

    private SkillFindSearch(String categoryFilter, List<String> tagFilters,
                              List<SkillInfo> skills, List<SearchDocument> documents,
                              Map<String, SkillInfo> skillByName, SearchEngine engine) {
        this.categoryFilter = categoryFilter;
        this.tagFilters = tagFilters != null ? List.copyOf(tagFilters) : List.of();
        this.skills = List.copyOf(skills);
        this.documents = List.copyOf(documents);
        this.skillByName = Map.copyOf(skillByName);
        this.engine = engine;
    }

    public static SkillFindSearch build(List<SkillInfo> skills, String categoryFilter, List<String> tagFilters) {
        List<SkillInfo> filtered = applyHardFilters(skills, categoryFilter, tagFilters);
        List<SearchDocument> docs = new ArrayList<>();
        Map<String, SkillInfo> byName = new HashMap<>();
        for (SkillInfo skill : filtered) {
            SearchDocument doc = SkillSearchDocumentAdapter.toDocument(skill);
            docs.add(doc);
            byName.put(skill.getName(), skill);
        }
        SearchEngine searchEngine = SearchEngine.builder()
                .scorer(new L4SkillSearchScorer(categoryFilter, tagFilters))
                .skillPreset()
                .optimalPipeline()
                .indexRecallMode(IndexRecallMode.NONE)
                .build();
        searchEngine.index(docs);
        return new SkillFindSearch(categoryFilter, tagFilters, filtered, docs, byName, searchEngine);
    }

    public SkillSearchUtil.SearchResult search(String query, int topK) {
        Map<String, Double> scores = new LinkedHashMap<>();
        List<SkillInfo> matched = new ArrayList<>();

        if (skills.isEmpty()) {
            return new SkillSearchUtil.SearchResult(List.of(), scores);
        }

        String q = query != null ? query.trim() : "";
        if (q.isEmpty()) {
            for (SkillInfo skill : skills) {
                double score = new L4SkillSearchScorer(categoryFilter, tagFilters)
                        .score(SkillSearchDocumentAdapter.toDocument(skill), "", List.of());
                if (score > 0) {
                    scores.put(skill.getName(), score);
                    matched.add(skill);
                }
            }
        } else {
            int limit = topK > 0 ? topK : skills.size();
            List<SearchResult> results = engine.search(q, documents, limit);
            for (SearchResult result : results) {
                SkillInfo skill = skillByName.get(result.document().getId());
                if (skill != null && result.score() > 0) {
                    scores.put(skill.getName(), result.score());
                    matched.add(skill);
                }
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

    private static List<SkillInfo> applyHardFilters(List<SkillInfo> skills,
                                                    String categoryFilter,
                                                    List<String> tagFilters) {
        if (skills == null || skills.isEmpty()) {
            return List.of();
        }
        List<String> tagFilterLower = tagFilters != null
                ? tagFilters.stream().map(String::toLowerCase).toList()
                : List.of();
        List<SkillInfo> out = new ArrayList<>();
        for (SkillInfo skill : skills) {
            if (categoryFilter != null) {
                String cat = skill.getMetadata().getCategory();
                if (cat == null || !cat.equalsIgnoreCase(categoryFilter)) {
                    continue;
                }
            }
            if (!tagFilterLower.isEmpty()) {
                boolean hit = skill.getMetadata().getTags().stream()
                        .anyMatch(t -> tagFilterLower.stream()
                                .anyMatch(f -> t.equalsIgnoreCase(f)));
                if (!hit) {
                    continue;
                }
            }
            out.add(skill);
        }
        return out;
    }
}
