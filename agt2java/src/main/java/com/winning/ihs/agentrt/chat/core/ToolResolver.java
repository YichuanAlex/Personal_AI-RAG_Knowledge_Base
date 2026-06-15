package com.winning.ihs.agentrt.chat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolKeys;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.tools.cli.CliToolService;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.loader.RestToolKeys;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工具解析器 — 根据 agent 和 template 配置解析可用的 ToolCallback 列表。
 *
 * 从 LoopTurn.java 提取：resolveToolCallbacks()。
 *
 * MCP 工具三层路由（设计文档 2.1）：
 *   - MCP 工具数 < threshold → 全量注入所有 MCP 工具，移除 mcp_search
 *   - MCP 工具数 ≥ threshold → 仅注入 mcp_search + mcp_call + mcp_status，System Prompt 注入 server 概要
 */
public class ToolResolver {

    private static final Logger log = LoggerFactory.getLogger(ToolResolver.class);

    private static final Set<String> MCP_DISCOVERY_TOOLS = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> CLI_DISCOVERY_TOOLS = AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> REST_DISCOVERY_TOOLS = AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> DB_BRIDGE_TOOLS = AgentResourceAllow.DB_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> FEDERATED_DISCOVERY_TOOLS = AgentResourceAllow.DISCOVERY_BRIDGE_TOOLS;

    /**
     * 解析工具回调 — 对应 TS ResolveTools.resolveTools。
     */
    public static List<ToolCallback> resolveToolCallbacks(AgentInfo agent, PromptTemplate template,
                                                           List<ToolCallback> builtinToolCallbacks) {
        List<ToolCallback> callbacks = new ArrayList<>(builtinToolCallbacks);
        if (!MemoryToolSupport.isEnabled()) {
            callbacks.removeIf(cb -> MemoryToolSupport.isMemoryTool(cb.getToolDefinition().name()));
        }

        int mcpToolCount = 0;
        Set<String> injectedMcpToolNames = Set.of();
        boolean mcpSearchMode = false;
        try {
            if (McpClientService.INSTANCE != null) {
                if (BundleScopeService.INSTANCE != null && BundleRuntime.isDgSpaceEnabled()) {
                    BundleScopeService.INSTANCE.ensureScopeMcpsConnected();
                }
                List<ToolCallback> mcpTools = filterMcpToolsByScope(
                        McpClientService.INSTANCE.getToolCallbacks(), agent);
                mcpToolCount = (mcpTools != null) ? mcpTools.size() : 0;
                int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();

                if (mcpToolCount > 0 && mcpToolCount < threshold) {
                    callbacks.addAll(mcpTools);
                    injectedMcpToolNames = mcpTools.stream()
                            .map(cb -> cb.getToolDefinition().name())
                            .collect(Collectors.toUnmodifiableSet());
                    callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name()));
                    log.debug("MCP full-inject mode: {} tools (< threshold {})", mcpToolCount, threshold);
                } else if (mcpToolCount >= threshold) {
                    mcpSearchMode = true;
                    log.debug("MCP search mode: {} tools (>= threshold {}), mcp_search + mcp_call enabled",
                            mcpToolCount, threshold);
                }
                if (mcpToolCount == 0) {
                    callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
                }
            } else {
                callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
            }
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
            callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
        }

        int cliToolCount = 0;
        Set<String> injectedCliToolNames = Set.of();
        boolean cliSearchMode = false;
        try {
            if (CliToolService.INSTANCE != null) {
                List<ToolCallback> cliTools = CliToolService.INSTANCE.getToolCallbacksForAgent(agent);
                cliToolCount = cliTools != null ? cliTools.size() : 0;
                int cliThreshold = AgentRTProp.INSTANCE.getCliSearchThreshold();

                if (cliToolCount > 0 && cliToolCount < cliThreshold) {
                    callbacks.addAll(cliTools);
                    injectedCliToolNames = cliTools.stream()
                            .map(cb -> cb.getToolDefinition().name())
                            .collect(Collectors.toUnmodifiableSet());
                    callbacks.removeIf(cb -> CLI_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
                    log.debug("CLI full-inject mode: {} tools (< threshold {})", cliToolCount, cliThreshold);
                } else if (cliToolCount >= cliThreshold) {
                    cliSearchMode = true;
                    log.debug("CLI search mode: {} tools (>= threshold {}), cli_search + cli_tool enabled",
                            cliToolCount, cliThreshold);
                }
                if (cliToolCount == 0) {
                    callbacks.removeIf(cb -> CLI_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
                }
            } else {
                callbacks.removeIf(cb -> CLI_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
            }
        } catch (Exception e) {
            log.debug("No CLI tools available: {}", e.getMessage());
            callbacks.removeIf(cb -> CLI_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
        }

        int restToolCount = 0;
        Set<String> injectedRestToolNames = Set.of();
        boolean restSearchMode = false;
        boolean sessionRestReady = SessionRestAuthGate.isRestAvailableForCurrentSession();
        try {
            if (sessionRestReady && RestToolService.INSTANCE != null && RestToolService.INSTANCE.isActive()) {
                int restThreshold = AgentRTProp.INSTANCE.getRestSearchThreshold();
                restToolCount = RestToolService.INSTANCE.getEstimatedToolCount();

                if (restToolCount > 0 && restToolCount < restThreshold) {
                    List<ToolCallback> restTools = filterRestToolsByScope(
                            RestToolService.INSTANCE.getToolCallbacks(), agent);
                    callbacks.addAll(restTools);
                    injectedRestToolNames = restTools.stream()
                            .map(cb -> cb.getToolDefinition().name())
                            .collect(Collectors.toUnmodifiableSet());
                    callbacks.removeIf(cb -> {
                        String name = cb.getToolDefinition().name();
                        return "rest_search".equals(name) || "rest_list_services".equals(name)
                                || "rest_help".equals(name);
                    });
                    log.debug("Rest full-inject mode: {} tools (< threshold {})", restToolCount, restThreshold);
                } else if (restToolCount >= restThreshold) {
                    restSearchMode = true;
                    log.debug("Rest search mode: {} tools (>= threshold {}), rest bridge enabled",
                            restToolCount, restThreshold);
                }
                if (restToolCount == 0) {
                    callbacks.removeIf(cb -> REST_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
                }
            } else {
                callbacks.removeIf(cb -> REST_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
            }
        } catch (Exception e) {
            log.debug("No Rest tools available: {}", e.getMessage());
            callbacks.removeIf(cb -> REST_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
        }

        callbacks = applyEnabledToolsFilter(callbacks, agent, template,
                mcpToolCount, mcpSearchMode, injectedMcpToolNames,
                cliToolCount, cliSearchMode, injectedCliToolNames,
                restToolCount, restSearchMode, injectedRestToolNames);

        boolean federatedDiscoveryActive = ToolDiscoverySupport.isFederatedDiscoveryActive(agent);
        if (federatedDiscoveryActive) {
            callbacks.removeIf(cb -> ToolDiscoverySupport.isHiddenFromLlm(cb.getToolDefinition().name()));
            log.debug("Federated tool discovery active: tool_search enabled, family search tools hidden");
        }

        if (agent != null && (AgentResourceAllow.hasToolPolicy(agent) || AgentResourceAllow.hasMcpPolicy(agent))) {
            callbacks = callbacks.stream()
                    .filter(cb -> AgentResourceAllow.isCallableTool(agent, cb.getToolDefinition().name()))
                    .collect(Collectors.toList());
            log.info("Agent {} resource policy applied, {} callbacks remaining",
                    agent.getName(), callbacks.size());
        }

        callbacks = applySessionConnectorFilter(callbacks, agent);

        return callbacks;
    }

    private static List<ToolCallback> applySessionConnectorFilter(List<ToolCallback> callbacks, AgentInfo agent) {
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return callbacks;
        }
        SessionConnectorPreference.SessionConnectorState pref = SessionConnectorPreference.getState(sessionId);
        if (pref.disabledMcp().isEmpty()
                && SessionRestAuthGate.isRestAvailableForSession(sessionId)
                && !needsDbConnectorFilter()) {
            return callbacks;
        }
        Set<String> mcpServers = new HashSet<>();
        if (McpClientService.INSTANCE != null) {
            McpClientService.INSTANCE.listClients().forEach(c -> {
                if (c != null && c.name != null) {
                    mcpServers.add(c.name);
                }
            });
        }
        return callbacks.stream()
                .filter(cb -> {
                    String name = cb.getToolDefinition().name();
                    if (REST_DISCOVERY_TOOLS.contains(name) || isRestRuntimeTool(name)) {
                        return SessionRestAuthGate.isRestAvailableForSession(sessionId);
                    }
                    if (MCP_DISCOVERY_TOOLS.contains(name)) {
                        return pref.disabledMcp().isEmpty();
                    }
                    String mcpServer = McpToolKeys.resolveServerName(name, mcpServers);
                    if (!mcpServer.isEmpty() && mcpServers.contains(mcpServer)) {
                        return SessionConnectorPreference.isMcpEnabled(sessionId, mcpServer);
                    }
                    if (DB_BRIDGE_TOOLS.contains(name)) {
                        return WorkspaceDbGate.isDbAvailableForSession(sessionId);
                    }
                    return true;
                })
                .collect(Collectors.toList());
    }

    private static boolean isRestRuntimeTool(String toolName) {
        return RestToolKeys.parse(toolName) != null;
    }

    private static boolean needsDbConnectorFilter() {
        return DbQueryTool.hasConfig() && !WorkspaceDbGate.isDbAvailableForCurrentSession();
    }

    private static List<ToolCallback> applyEnabledToolsFilter(List<ToolCallback> callbacks, AgentInfo agent,
                                                            PromptTemplate template, int mcpToolCount,
                                                            boolean mcpSearchMode, Set<String> injectedMcpToolNames,
                                                            int cliToolCount, boolean cliSearchMode,
                                                            Set<String> injectedCliToolNames,
                                                            int restToolCount, boolean restSearchMode,
                                                            Set<String> injectedRestToolNames) {
        if (template.getEnabledTools() == null || template.getEnabledTools().isEmpty()) {
            return callbacks;
        }
        Set<String> enabledSet = new HashSet<>(template.getEnabledTools());
        if (enabledSet.contains("*")) {
            return callbacks;
        }
        Set<String> alwaysAllow = new HashSet<>();
        boolean notPlan = agent == null || !"plan".equalsIgnoreCase(agent.getName());
        if (mcpToolCount > 0 && notPlan) {
            alwaysAllow.addAll(MCP_DISCOVERY_TOOLS);
        }
        if (mcpSearchMode) {
            alwaysAllow.addAll(MCP_DISCOVERY_TOOLS);
        } else if (mcpToolCount > 0) {
            alwaysAllow.addAll(injectedMcpToolNames);
        }
        if (cliToolCount > 0 && notPlan) {
            alwaysAllow.addAll(CLI_DISCOVERY_TOOLS);
        }
        if (cliSearchMode) {
            alwaysAllow.addAll(CLI_DISCOVERY_TOOLS);
        } else if (cliToolCount > 0) {
            alwaysAllow.addAll(injectedCliToolNames);
        }
        if (restToolCount > 0 && notPlan) {
            alwaysAllow.addAll(REST_DISCOVERY_TOOLS);
        }
        if (restSearchMode) {
            alwaysAllow.addAll(REST_DISCOVERY_TOOLS);
        } else if (restToolCount > 0) {
            alwaysAllow.addAll(injectedRestToolNames);
            alwaysAllow.add("rest_status");
            alwaysAllow.add("rest_call");
        }
        if (ToolDiscoverySupport.isFederatedDiscoveryActive(agent)) {
            alwaysAllow.addAll(FEDERATED_DISCOVERY_TOOLS);
        }
        if (DbQueryTool.hasConfig() && notPlan && WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            alwaysAllow.addAll(DB_BRIDGE_TOOLS);
        }
        return callbacks.stream()
                .filter(cb -> {
                    String name = cb.getToolDefinition().name();
                    return alwaysAllow.contains(name) || enabledSet.contains(name);
                })
                .collect(Collectors.toList());
    }

    /** Plan 等：tools.allow 为显式白名单（无 *），仅向模型暴露 ALLOW 工具。 */
    public static boolean usesExplicitToolAllowList(AgentInfo agent) {
        if (agent == null || agent.getTools() == null) {
            return false;
        }
        List<String> allow = agent.getTools().getAllow();
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }

    private static List<ToolCallback> filterMcpToolsByScope(List<ToolCallback> mcpTools, AgentInfo agent) {
        if (mcpTools == null || mcpTools.isEmpty()) {
            return List.of();
        }
        List<ToolCallback> scoped = mcpTools;
        if (BundleScopeService.INSTANCE != null && BundleRuntime.isDgSpaceEnabled()) {
            Set<String> allowedServers = BundleScopeService.INSTANCE.getCurrentMcpServerNames();
            if (allowedServers.isEmpty()) {
                return List.of();
            }
            scoped = mcpTools.stream()
                    .filter(cb -> {
                        String server = McpToolKeys.resolveServerName(
                                cb.getToolDefinition().name(), allowedServers);
                        return !server.isEmpty() && allowedServers.contains(server);
                    })
                    .collect(Collectors.toList());
        }
        if (agent != null && (AgentResourceAllow.hasToolPolicy(agent) || AgentResourceAllow.hasMcpPolicy(agent))) {
            scoped = scoped.stream()
                    .filter(cb -> AgentResourceAllow.isCallableTool(agent, cb.getToolDefinition().name()))
                    .collect(Collectors.toList());
        }
        return scoped;
    }

    private static List<ToolCallback> filterRestToolsByScope(List<ToolCallback> restTools, AgentInfo agent) {
        if (restTools == null || restTools.isEmpty()) {
            return List.of();
        }
        if (agent != null && AgentResourceAllow.hasToolPolicy(agent)) {
            return restTools.stream()
                    .filter(cb -> AgentResourceAllow.isCallableTool(agent, cb.getToolDefinition().name()))
                    .collect(Collectors.toList());
        }
        return restTools;
    }

}
