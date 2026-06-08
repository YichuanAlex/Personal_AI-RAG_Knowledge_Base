package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 单分区倒排索引 — 加速 rest_search */
public final class RestPartitionSearchIndex {

    private final List<RestToolInfo> tools;
    private final Map<String, Set<Integer>> inverted;

    private RestPartitionSearchIndex(List<RestToolInfo> tools, Map<String, Set<Integer>> inverted) {
        this.tools = List.copyOf(tools);
        this.inverted = inverted;
    }

    public static RestPartitionSearchIndex build(List<RestToolInfo> tools) {
        Map<String, Set<Integer>> inverted = new HashMap<>();
        for (int i = 0; i < tools.size(); i++) {
            for (String token : tokenize(toolText(tools.get(i)))) {
                inverted.computeIfAbsent(token, k -> new HashSet<>()).add(i);
            }
        }
        return new RestPartitionSearchIndex(tools, inverted);
    }

    public int size() {
        return tools.size();
    }

    public List<RestToolInfo> search(String query, int topK) {
        if (tools.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return tools.stream().limit(topK).toList();
        }
        List<String> tokens = RestSearchIndex.tokenizePublic(q);
        Set<Integer> candidates = null;
        for (String token : tokens) {
            Set<Integer> posting = inverted.get(token);
            if (posting == null || posting.isEmpty()) {
                continue;
            }
            if (candidates == null) {
                candidates = new HashSet<>(posting);
            } else {
                candidates.retainAll(posting);
            }
        }
        if (candidates == null || candidates.isEmpty()) {
            return RestSearchIndex.search(tools, query, null, topK);
        }
        List<RestSearchIndex.ScoredTool> scored = new ArrayList<>();
        for (int idx : candidates) {
            RestToolInfo info = tools.get(idx);
            double score = RestSearchIndex.scoreTool(info, q, tokens);
            if (score > 0) {
                scored.add(new RestSearchIndex.ScoredTool(info, score));
            }
        }
        scored.sort(Comparator.comparingDouble(RestSearchIndex.ScoredTool::score).reversed());
        return scored.stream().limit(topK).map(RestSearchIndex.ScoredTool::info).toList();
    }

    private static String toolText(RestToolInfo info) {
        StringBuilder sb = new StringBuilder();
        sb.append(info.operationId()).append(' ');
        sb.append(info.description()).append(' ');
        sb.append(info.path()).append(' ');
        sb.append(info.partitionCode()).append(' ');
        sb.append(info.swaggerGroup()).append(' ');
        if (info.tags() != null) {
            sb.append(String.join(" ", info.tags()));
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        for (String part : text.split("[^a-zA-Z0-9\\u4e00-\\u9fff]+")) {
            if (!part.isBlank() && part.length() > 1) {
                tokens.add(part);
            }
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4e00 && c <= 0x9fff) {
                tokens.add(String.valueOf(c));
            }
        }
        return tokens;
    }
}
