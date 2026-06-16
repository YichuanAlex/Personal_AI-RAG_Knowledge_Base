package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.bundle.BundleMcpLoader;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import org.springframework.ai.tool.ToolCallback;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * MCP 工具解析 — 仅按 server 可见性聚合，不做单工具权限过滤。
 *
 * 工具数 &lt; threshold → 全量注入并移除 mcp_search；
 * 工具数 ≥ threshold → 搜索模式，保留 mcp_search / mcp_call / mcp_status。
 */
public final class McpToolResolver {

    private static final Logger log = LoggerFactory.getLogger(McpToolResolver.class);

    private static final Set<String> DISCOVERY_TOOLS = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;

    private McpToolResolver() {
    }

    public static ToolFamilyResolution resolve(
            AgentInfo agent,
            List<ToolCallback> callbacks,
            Set<String> allowedServers) {
        if (McpClientService.INSTANCE == null) {
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
        if (allowedServers == null || allowedServers.isEmpty()) {
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
        try {
            scheduleAgentMcpConnections(agent, allowedServers);
            Set<String> connectedServers =
                    McpClientService.INSTANCE.filterConnectedServers(allowedServers);
            if (connectedServers.isEmpty()) {
                if (log.isDebugEnabled() && allowedServers.size() > 0) {
                    log.debug("MCP resolve: no connected servers among {} allowed, skipping tool load",
                            allowedServers.size());
                }
                ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
                return ToolFamilyResolution.empty();
            }
            if (connectedServers.size() < allowedServers.size() && log.isDebugEnabled()) {
                log.debug("MCP resolve: using {} connected server(s), skipping {} not connected",
                        connectedServers.size(), allowedServers.size() - connectedServers.size());
            }
            int count = McpClientService.INSTANCE.countToolsForServers(connectedServers);
            int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
            if (count > 0 && count < threshold) {
                List<ToolCallback> mcpTools =
                        McpClientService.INSTANCE.getToolCallbacksForServers(connectedServers);
                callbacks.addAll(mcpTools);
                ToolResolverOps.removeNamedTool(callbacks, "mcp_search");
                log.debug("MCP full-inject mode: {} tools (< threshold {})", count, threshold);
                return new ToolFamilyResolution(
                        count,
                        false,
                        ToolResolverOps.injectedNamesIfNeeded(agent, mcpTools));
            }
            if (count >= threshold) {
                log.debug("MCP search mode: {} tools (>= threshold {})", count, threshold);
                return new ToolFamilyResolution(count, true, Set.of());
            }
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
    }

    /** 当前 agent 可见且策略放行的 MCP server（bundle scope ∩ mcp.allow）。 */
    public static Set<String> resolveAllowedServersForAgent(AgentInfo agent) {
        Set<String> scoped = resolveMcpServersForAgent(agent);
        if (scoped.isEmpty()) {
            return Set.of();
        }
        Set<String> allowed = new HashSet<>();
        for (String server : scoped) {
            if (agent == null || AgentResourceAllow.isAllowedMcpServer(agent, server)) {
                allowed.add(server);
            }
        }
        return allowed;
    }

    /** 将 agent 可见的 MCP 写入运行时并异步调度连接，不阻塞 resolve 线程。 */
    private static void scheduleAgentMcpConnections(AgentInfo agent, Set<String> allowedServers) {
        if (BundleScopeService.INSTANCE == null || !BundleRuntime.isDgSpaceEnabled()) {
            return;
        }
        ScopedBundle bundle = BundleScopeService.INSTANCE.getBundleForAgent(agent);
        for (BundleMcpLoader.McpResource resource : bundle.mcps()) {
            if (!allowedServers.contains(resource.name())) {
                continue;
            }
            McpRuntimeRegistry.applyScopedMcp(resource);
            McpRuntimeRegistry.ensureConnected(resource);
        }
    }

    private static Set<String> resolveMcpServersForAgent(AgentInfo agent) {
        if (BundleScopeService.INSTANCE == null || !BundleRuntime.isDgSpaceEnabled()) {
            return Set.of();
        }
        return BundleScopeService.INSTANCE.getBundleForAgent(agent).mcpServerNames();
    }
}
