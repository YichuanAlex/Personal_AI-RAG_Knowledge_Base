package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.cli.CliFindSearch;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import com.winning.ihs.agentrt.tools.cli.CliToolService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class CliFamilySearcher implements ToolFamilySearcher {

    @Override
    public ToolFamily family() {
        return ToolFamily.CLI;
    }

    @Override
    public boolean isAvailable(AgentInfo agent) {
        if (CliToolService.INSTANCE == null) {
            return false;
        }
        try {
            return !CliToolService.INSTANCE.getToolCallbacksForAgent(agent).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public List<ToolSearchHit> search(String query, String scope, int topK, AgentInfo agent) {
        AgentInfo resolved = agent != null ? agent : resolveCurrentAgent();
        if (CliToolService.INSTANCE == null) {
            return List.of();
        }
        List<CliToolEntry> all = CliToolService.INSTANCE.getEntriesForAgent(resolved);
        if (all.isEmpty()) {
            return List.of();
        }

        List<CliToolEntry> candidates = all;
        if (scope != null && !scope.isBlank()) {
            String pkg = scope.toLowerCase(Locale.ROOT);
            candidates = all.stream()
                    .filter(e -> e.packageCode().toLowerCase(Locale.ROOT).contains(pkg))
                    .toList();
        }

        CliFindSearch findSearch = CliFindSearch.build(candidates);
        var scored = findSearch.searchScored(query, topK);

        List<ToolSearchHit> hits = new ArrayList<>(scored.size());
        for (var st : scored) {
            CliToolEntry entry = st.entry();
            String desc = entry.description() != null ? entry.description() : "";
            hits.add(new ToolSearchHit(
                    ToolFamily.CLI,
                    entry.exposeAs(),
                    st.score(),
                    entry.displayName() != null ? entry.displayName() : entry.exposeAs(),
                    truncate(desc, 200),
                    ToolSearchHit.metaOf(
                            "package", entry.packageCode(),
                            "permission", entry.permission())));
        }
        return hits;
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        return runtime != null ? runtime.info() : null;
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text == null ? "" : text;
        }
        return text.substring(0, max) + "...";
    }
}
