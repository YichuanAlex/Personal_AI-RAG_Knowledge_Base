package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Rest 工具元数据与检索 — search 已委托 find P-OPT；legacy 方法供 bench 对比。
 */
public final class RestSearchIndex {

    private static final double WEIGHT_OPERATION_ID = 3.0;
    private static final double WEIGHT_SUMMARY = 2.0;
    private static final double WEIGHT_PATH = 1.5;
    private static final double WEIGHT_TAG = 1.0;

    private RestSearchIndex() {}

    /** 全量候选搜索（find P-OPT） */
    public static List<RestToolInfo> search(List<RestToolInfo> candidates, String query, String partition, int topK) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<RestToolInfo> pool = candidates;
        if (partition != null && !partition.isBlank()) {
            pool = candidates.stream()
                    .filter(t -> partition.equals(t.partitionCode()))
                    .toList();
        }
        return RestPartitionSearchIndex.build(pool).search(query, topK);
    }

    /** 旧算法全量搜索 — bench 对比用 */
    public static List<RestToolInfo> searchLegacy(List<RestToolInfo> candidates, String query, int topK) {
        return searchLegacyScored(candidates, query, topK).stream()
                .map(ScoredTool::info)
                .toList();
    }

    public static List<ScoredTool> searchLegacyScored(List<RestToolInfo> candidates, String query, int topK) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return candidates.stream()
                    .limit(Math.max(topK, 1))
                    .map(t -> new ScoredTool(t, 0))
                    .toList();
        }
        List<String> tokens = tokenizeLegacy(q);
        List<Scored> scored = new ArrayList<>();
        for (RestToolInfo info : candidates) {
            double score = scoreLegacy(info, q, tokens);
            if (score > 0) {
                scored.add(new Scored(info, score));
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.stream()
                .limit(topK > 0 ? topK : scored.size())
                .map(s -> new ScoredTool(s.info(), s.score()))
                .toList();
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

    /** @deprecated 生产已改用 find 管道，保留供测试/对比 */
    @Deprecated
    public static double scoreTool(RestToolInfo info, String q, List<String> tokens) {
        return scoreLegacy(info, q, tokens);
    }

    /** @deprecated 生产已改用 find 管道，保留供测试/对比 */
    @Deprecated
    public static List<String> tokenizePublic(String q) {
        return tokenizeLegacy(q);
    }

    private static double scoreLegacy(RestToolInfo info, String q, List<String> tokens) {
        double total = 0;
        total += fieldScoreLegacy(info.operationId(), q, tokens, WEIGHT_OPERATION_ID);
        total += fieldScoreLegacy(info.description(), q, tokens, WEIGHT_SUMMARY);
        total += fieldScoreLegacy(info.path(), q, tokens, WEIGHT_PATH);
        if (info.tags() != null) {
            for (String tag : info.tags()) {
                total += fieldScoreLegacy(tag, q, tokens, WEIGHT_TAG);
            }
        }
        total += fieldScoreLegacy(info.partitionCode(), q, tokens, WEIGHT_TAG);
        total += fieldScoreLegacy(info.swaggerGroup(), q, tokens, WEIGHT_TAG);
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

    private static double fieldScoreLegacy(String field, String q, List<String> tokens, double weight) {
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

    private static List<String> tokenizeLegacy(String q) {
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

    public record ScoredTool(RestToolInfo info, double score) {}
}
