package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpCircuitBreaker;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.mcp.McpFindSearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class McpFamilySearcher implements ToolFamilySearcher {

    @Override
    public ToolFamily family() {
        return ToolFamily.MCP;
    }

    @Override
    public boolean isAvailable(AgentInfo agent) {
        return McpClientService.INSTANCE != null;
    }

    @Override
    public List<ToolSearchHit> search(String query, String scope, int topK, AgentInfo agent) {
        if (!isAvailable(agent)) {
            return List.of();
        }
        List<McpToolInfo> allTools;
        try {
            allTools = McpClientService.INSTANCE.getToolInfoList();
        } catch (Exception e) {
            return List.of();
        }
        if (allTools == null || allTools.isEmpty()) {
            return List.of();
        }

        List<McpToolInfo> available = allTools.stream()
                .filter(t -> {
                    McpCircuitBreaker breaker = McpClientService.INSTANCE.getCircuitBreaker(t.clientName());
                    return breaker == null || breaker.getState() != McpCircuitBreaker.State.OPEN;
                })
                .collect(Collectors.toList());

        available = McpAgentScope.filterTools(agent, available);

        List<McpToolInfo> candidates = available;
        if (scope != null && !scope.isBlank()) {
            String serverLower = scope.toLowerCase(Locale.ROOT);
            candidates = available.stream()
                    .filter(t -> t.clientName().toLowerCase(Locale.ROOT).contains(serverLower))
                    .collect(Collectors.toList());
        }

        McpFindSearch findSearch = McpFindSearch.build(candidates);
        var scored = findSearch.searchScored(query, topK);

        List<ToolSearchHit> hits = new ArrayList<>(scored.size());
        for (var st : scored) {
            McpToolInfo tool = st.tool();
            String desc = tool.description() != null ? tool.description() : "";
            hits.add(new ToolSearchHit(
                    ToolFamily.MCP,
                    tool.key(),
                    st.score(),
                    tool.originalName(),
                    truncate(desc, 200),
                    ToolSearchHit.metaOf("server", tool.clientName())));
        }
        return hits;
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text == null ? "" : text;
        }
        return text.substring(0, max) + "...";
    }
}
