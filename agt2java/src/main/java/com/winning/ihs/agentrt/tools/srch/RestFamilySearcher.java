package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.rest.loader.RestGoldenRegistry;
import com.winning.ihs.agentrt.rest.loader.RestSearchIndex;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.List;

public final class RestFamilySearcher implements ToolFamilySearcher {

    @Override
    public ToolFamily family() {
        return ToolFamily.REST;
    }

    @Override
    public boolean isAvailable(AgentInfo agent) {
        return SessionRestAuthGate.isRestAvailableForCurrentSession()
                && RestToolService.INSTANCE != null
                && RestToolService.INSTANCE.isActive();
    }

    @Override
    public List<ToolSearchHit> search(String query, String scope, int topK, AgentInfo agent) {
        if (!isAvailable(agent)) {
            return List.of();
        }
        List<ToolSearchHit> hits = new ArrayList<>();
        RestGoldenRegistry.match(query).ifPresent(golden -> {
            if (scope == null || scope.isBlank() || scope.equals(golden.partition())) {
                hits.add(new ToolSearchHit(
                        ToolFamily.REST,
                        golden.toolKey(),
                        1.0,
                        golden.toolKey(),
                        "golden: " + query,
                        ToolSearchHit.metaOf("partition", golden.partition(), "golden", "true")));
            }
        });
        List<RestSearchIndex.ScoredTool> scored = RestToolService.INSTANCE.searchScored(query, scope, topK);
        for (RestSearchIndex.ScoredTool st : scored) {
            RestToolInfo info = st.info();
            if (hits.stream().anyMatch(h -> h.toolKey().equals(info.toolKey()))) {
                continue;
            }
            String desc = info.description() != null ? info.description() : "";
            hits.add(new ToolSearchHit(
                    ToolFamily.REST,
                    info.toolKey(),
                    st.score(),
                    info.operationId(),
                    truncate(desc, 200),
                    ToolSearchHit.metaOf(
                            "partition", info.partitionCode(),
                            "group", info.swaggerGroup(),
                            "method", info.method(),
                            "path", info.path())));
        }
        return hits.stream().limit(topK).toList();
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text == null ? "" : text;
        }
        return text.substring(0, max) + "...";
    }
}
