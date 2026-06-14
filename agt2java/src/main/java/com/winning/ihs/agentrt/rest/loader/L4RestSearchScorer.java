package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;

import java.util.List;

/**
 * REST 加权评分 — find L4WeightedFieldScorer + 原 RestSearchIndex 业务 bonus。
 */
public final class L4RestSearchScorer implements L4Scorer {

    private static final double WEIGHT_TAG = 1.0;
    private static final double WEIGHT_PATH = 1.5;

    private final L4WeightedFieldScorer fieldScorer = L4WeightedFieldScorer.builder()
            .mapField("operationId", 3.0)
            .mapField("description", 2.0)
            .mapField("path", 1.5)
            .mapField("tag", 1.0)
            .mapField("partitionCode", 1.0)
            .mapField("swaggerGroup", 1.0)
            .build();

    @Override
    public double score(SearchDocument document, String query, List<String> tokens) {
        if (document == null) {
            return 0;
        }
        double total = fieldScorer.score(document, query, tokens);
        var fields = document.getFields();
        if (fields == null) {
            return total;
        }
        if (RestSearchIntentBoost.isDeptListIntent(query)) {
            total += RestSearchIntentBoost.deptListBoost(document);
            total -= RestSearchIntentBoost.deptListPenalty(document);
            total += RestSearchIntentBoost.deptListQueryAdjust(query, document);
        }
        if ("gateway-winex-base".equals(fields.get("partitionCode"))) {
            total += WEIGHT_TAG * 2;
        }
        String path = fields.get("path");
        String gatewayBase = AgentRTProp.INSTANCE.getRest().getGatewayBaseUrl();
        if (gatewayBase != null && !gatewayBase.isBlank()
                && path != null && !path.isBlank()
                && RestGatewayResolver.resolveBaseUrl(gatewayBase, path).isPresent()) {
            total += WEIGHT_PATH;
        }
        return total;
    }
}
