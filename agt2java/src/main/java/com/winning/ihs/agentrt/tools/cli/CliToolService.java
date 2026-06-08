package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
    * 数字空间 CLI 工具 — 从当前会话 Scope 读取 catalog 并执行
 */
@Service
public class CliToolService {

    public static volatile CliToolService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CliToolService.class);

    private final BundleScopeService resourceScopeService;

    public CliToolService(BundleScopeService resourceScopeService) {
        this.resourceScopeService = resourceScopeService;
        INSTANCE = this;
    }

    private ScopedBundle currentBundle() {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return new ScopedBundle("__none__", List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
        return resourceScopeService.getCurrentBundle();
    }

    public int getToolCount() {
        return currentBundle().cliTools().size();
    }

    public List<CliToolEntry> getEntries() {
        return currentBundle().cliTools();
    }

    public List<CliToolEntry> getEntriesForAgent(AgentInfo agent) {
        return filterByToolPolicy(getEntries(), agent);
    }

    public Optional<CliToolEntry> findByExposeAs(String exposeAs) {
        if (exposeAs == null) {
            return Optional.empty();
        }
        return currentBundle().cliTools().stream()
                .filter(e -> exposeAs.equals(e.exposeAs()))
                .findFirst();
    }

    public List<ToolCallback> getToolCallbacks() {
        return getToolCallbacksForAgent(null);
    }

    public List<ToolCallback> getToolCallbacksForAgent(AgentInfo agent) {
        return filterByToolPolicy(currentBundle().cliTools(), agent).stream()
                .<ToolCallback>map(CliToolCallback::new)
                .toList();
    }

    private static List<CliToolEntry> filterByToolPolicy(List<CliToolEntry> entries, AgentInfo agent) {
        if (agent == null || !AgentResourceAllow.hasToolPolicy(agent)) {
            return entries;
        }
        return entries.stream()
                .filter(e -> AgentResourceAllow.isCallableTool(agent, e.exposeAs()))
                .toList();
    }

    public String execute(String exposeAs, Map<String, Object> args) {
        CliToolEntry entry = findByExposeAs(exposeAs).orElse(null);
        if (entry == null) {
            return "{\"success\":false,\"error\":\"CLI tool not found: " + exposeAs + "\"}";
        }
        return CliToolExecutor.execute(entry, args);
    }

    public String help(String exposeAs, boolean toolLevel) {
        CliToolEntry entry = findByExposeAs(exposeAs).orElse(null);
        if (entry == null) {
            return "CLI tool not found: " + exposeAs;
        }
        return CliToolExecutor.fetchHelp(entry, toolLevel);
    }
}
