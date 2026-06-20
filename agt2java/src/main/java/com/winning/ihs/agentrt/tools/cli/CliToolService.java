package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.group.GroupSeat;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 数字空间 CLI 工具 — 从当前会话 Scope 读取 catalog 并执行。
 */
@Service
public class CliToolService {

    public static volatile CliToolService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CliToolService.class);

    public CliToolService() {
        INSTANCE = this;
    }

    private List<CliToolEntry> currentEffectiveEntries() {
        GroupSeat seat = GroupSeat.current();
        if (seat != null) {
            return seat.assets().cliTools();
        }
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return avatar.assets().cliTools();
        }
        Agent agent = Agent.current();
        if (agent != null) {
            return agent.assets().cliTools();
        }
        if (DgspaceService.isEnabled()) {
            return RuntimeAssetsLoader.loadMergedForCurrentRequest().cliTools();
        }
        return List.of();
    }

    public List<CliToolEntry> getEntries() {
        return currentEffectiveEntries();
    }

    public List<CliToolEntry> getEntriesFor(Avatar avatar) {
        if (avatar == null) {
            return getEntries();
        }
        return avatar.assets().cliTools();
    }

    public List<CliToolEntry> getEntriesFor(Agent agent) {
        if (agent == null) {
            return getEntries();
        }
        return agent.assets().cliTools();
    }

    public List<CliToolEntry> getEntriesForAgent(AgentInfo agent) {
        if (agent == null) {
            return getEntries();
        }
        return Avatar.assetsFor(agent).cliTools();
    }

    public Optional<CliToolEntry> findByExposeAs(String exposeAs) {
        if (exposeAs == null) {
            return Optional.empty();
        }
        return currentEffectiveEntries().stream()
                .filter(e -> exposeAs.equals(e.exposeAs()))
                .findFirst();
    }

    public List<AbstractAgentTool> getAgentToolsForAgent(AgentInfo agent) {
        return getEntriesForAgent(agent).stream()
                .map(this::toAgentTool)
                .toList();
    }

    private AbstractAgentTool toAgentTool(CliToolEntry entry) {
        CliToolCallback callback = new CliToolCallback(entry);
        ToolDefinition def = callback.getToolDefinition();
        ToolInfo info = ToolInfo.builder()
                .id(def.name())
                .description(def.description())
                .parameters(def.inputSchema())
                .build();
        return AbstractAgentTool.bind(info, callback);
    }

    public List<ToolCallback> getToolCallbacks() {
        return getToolCallbacksForAgent(null);
    }

    public List<ToolCallback> getToolCallbacksFor(Avatar avatar) {
        List<CliToolEntry> entries = avatar == null
                ? currentEffectiveEntries()
                : avatar.assets().cliTools();
        return entries.stream()
                .<ToolCallback>map(CliToolCallback::new)
                .toList();
    }

    public List<ToolCallback> getToolCallbacksFor(Agent agent) {
        List<CliToolEntry> entries = agent == null
                ? currentEffectiveEntries()
                : agent.assets().cliTools();
        return entries.stream()
                .<ToolCallback>map(CliToolCallback::new)
                .toList();
    }

    public List<ToolCallback> getToolCallbacksForAgent(AgentInfo agent) {
        return getAgentToolsForAgent(agent).stream().map(AbstractAgentTool::toCallback).toList();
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
