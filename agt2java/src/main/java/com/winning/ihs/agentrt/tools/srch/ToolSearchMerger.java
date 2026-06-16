package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** RRF 合并 + REST 业务 query 加权 */
public final class ToolSearchMerger {

    private static final Pattern REST_BUSINESS_QUERY = Pattern.compile(
            "科室|医生|患者|医嘱|Winex|Akso|winex|akso|住院|门诊|会诊|病区|组织|机构|员工|employee|人员|职员",
            Pattern.CASE_INSENSITIVE);

    private ToolSearchMerger() {}

    public static List<ToolSearchHit> merge(
            String query,
            Map<ToolFamily, List<ToolSearchHit>> perFamily,
            ToolDiscoveryConfig cfg,
            int topK) {
        int k = cfg.getRrfK() > 0 ? cfg.getRrfK() : 60;
        boolean restBoost = looksLikeRestBusinessQuery(query);
        double boostFactor = 1.0 + Math.max(cfg.getRestBusinessBoost(), 0);

        Map<String, Double> rrfScores = new LinkedHashMap<>();
        Map<String, ToolSearchHit> hitsByKey = new LinkedHashMap<>();

        for (Map.Entry<ToolFamily, List<ToolSearchHit>> entry : perFamily.entrySet()) {
            List<ToolSearchHit> ranked = entry.getValue();
            for (int rank = 0; rank < ranked.size(); rank++) {
                ToolSearchHit hit = ranked.get(rank);
                String dedupeKey = hit.family().id() + ":" + hit.toolKey();
                double rrf = 1.0 / (k + rank + 1);
                if (restBoost && hit.family() == ToolFamily.REST) {
                    rrf *= boostFactor;
                }
                rrfScores.merge(dedupeKey, rrf, Double::sum);
                hitsByKey.putIfAbsent(dedupeKey, hit);
            }
        }

        List<Map.Entry<String, Double>> sorted = new ArrayList<>(rrfScores.entrySet());
        sorted.sort((a, b) -> {
            int byRrf = Double.compare(b.getValue(), a.getValue());
            if (byRrf != 0) {
                return byRrf;
            }
            ToolSearchHit hitA = hitsByKey.get(a.getKey());
            ToolSearchHit hitB = hitsByKey.get(b.getKey());
            if (hitA == null || hitB == null) {
                return 0;
            }
            return Double.compare(hitB.score(), hitA.score());
        });

        List<ToolSearchHit> merged = new ArrayList<>();
        for (Map.Entry<String, Double> entry : sorted) {
            ToolSearchHit base = hitsByKey.get(entry.getKey());
            if (base == null) {
                continue;
            }
            merged.add(new ToolSearchHit(
                    base.family(),
                    base.toolKey(),
                    entry.getValue(),
                    base.title(),
                    base.description(),
                    base.meta()));
            if (merged.size() >= topK) {
                break;
            }
        }
        return merged;
    }

    static boolean looksLikeRestBusinessQuery(String query) {
        if (query == null || query.isBlank()) {
            return false;
        }
        return REST_BUSINESS_QUERY.matcher(query).find();
    }
}
