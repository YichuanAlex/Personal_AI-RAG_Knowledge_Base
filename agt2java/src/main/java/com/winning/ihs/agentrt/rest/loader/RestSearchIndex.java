package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 关键词搜索 Rest 操作 — O(N) 初版，与 McpSearchTool 评分思路对齐 */
public final class RestSearchIndex {

    private static final double WEIGHT_OPERATION_ID = 3.0;
    private static final double WEIGHT_SUMMARY = 2.0;
    private static final double WEIGHT_PATH = 1.5;
    private static final double WEIGHT_TAG = 1.0;

    private RestSearchIndex() {}

    public static List<RestToolInfo> search(List<RestToolInfo> candidates, String query, String partition, int topK) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return candidates.stream().limit(topK).toList();
        }
        List<String> tokens = tokenize(q);
        List<Scored> scored = new ArrayList<>();
        for (RestToolInfo info : candidates) {
            if (partition != null && !partition.isBlank() && !partition.equals(info.partitionCode())) {
                continue;
            }
            double score = score(info, q, tokens);
            if (score > 0) {
                scored.add(new Scored(info, score));
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.stream().limit(topK).map(s -> s.info()).toList();
    }

    public static RestToolInfo toToolInfo(RestOperation op) {
        String desc = op.summary();
        if (desc == null || desc.isBlank()) {
            desc = op.description();
        }
        if (desc == null || desc.isBlank()) {
            desc = op.method() + " " + op.path();
        }
        return new RestToolInfo(
                RestToolInfo.buildToolKey(op.partitionCode(), op.swaggerGroup(), op.operationId()),
                op.partitionCode(),
                op.swaggerGroup(),
                op.operationId(),
                op.path(),
                op.method(),
                desc,
                op.tags());
    }

    private static double score(RestToolInfo info, String q, List<String> tokens) {
        double total = 0;
        total += fieldScore(info.operationId(), q, tokens, WEIGHT_OPERATION_ID);
        total += fieldScore(info.description(), q, tokens, WEIGHT_SUMMARY);
        total += fieldScore(info.path(), q, tokens, WEIGHT_PATH);
        if (info.tags() != null) {
            for (String tag : info.tags()) {
                total += fieldScore(tag, q, tokens, WEIGHT_TAG);
            }
        }
        total += fieldScore(info.partitionCode(), q, tokens, WEIGHT_TAG);
        total += fieldScore(info.swaggerGroup(), q, tokens, WEIGHT_TAG);
        if ("gateway-winex-base".equals(info.partitionCode())) {
            total += WEIGHT_TAG * 2;
        }
        String gatewayBase = AgentRTProp.INSTANCE.getRest().getGatewayBaseUrl();
        if (gatewayBase != null && !gatewayBase.isBlank()
                && RestGatewayResolver.resolveBaseUrl(gatewayBase, info.path()).isPresent()) {
            total += WEIGHT_PATH;
        }
        return total;
    }

    private static double fieldScore(String field, String q, List<String> tokens, double weight) {
        if (field == null || field.isBlank()) {
            return 0;
        }
        String f = field.toLowerCase(Locale.ROOT);
        double s = 0;
        if (f.contains(q)) {
            s += weight * 2;
        }
        for (String t : tokens) {
            if (f.contains(t)) {
                s += weight;
            }
        }
        return s;
    }

    private static List<String> tokenize(String q) {
        List<String> tokens = new ArrayList<>();
        for (String part : q.split("\\s+")) {
            if (!part.isBlank()) {
                tokens.add(part);
            }
        }
        if (q.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)) {
            for (int i = 0; i < q.length(); i++) {
                char c = q.charAt(i);
                if (c >= 0x4e00 && c <= 0x9fff) {
                    tokens.add(String.valueOf(c));
                }
            }
        }
        return tokens;
    }

    private record Scored(RestToolInfo info, double score) {}

    /** 供 RestPartitionSearchIndex 使用的评分 */
    public static double scoreTool(RestToolInfo info, String q, List<String> tokens) {
        return score(info, q, tokens);
    }

    /** 供 RestPartitionSearchIndex 使用的分词 */
    public static List<String> tokenizePublic(String q) {
        return tokenize(q);
    }

    public record ScoredTool(RestToolInfo info, double score) {}
}
