package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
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
 * 工具数 &lt; threshold → 全量注入；
 * 工具数 ≥ threshold → 搜索模式，保留 mcp_call / mcp_help / mcp_status；发现统一走 tool_search。
 * 有 mcp.allow 但 server 尚未连接时仍保留执行/诊断桥，避免首轮对话无 MCP 入口。
 */
public final class McpToolResolver {

    private static final Logger log = LoggerFactory.getLogger(McpToolResolver.class);

    private static final Set<String> ALL_MCP_BRIDGES = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;

    private McpToolResolver() {
    }

    public static ToolFamilyResolution resolve(
            AgentInfo agent,
            List<ToolCallback> callbacks,
            Set<String> allowedServers) {
        if (McpClientService.INSTANCE == null) {
            ToolResolverOps.removeDiscoveryTools(callbacks, ALL_MCP_BRIDGES);
            return ToolFamilyResolution.empty();
        }
        if (allowedServers == null || allowedServers.isEmpty()) {
            ToolResolverOps.removeDiscoveryTools(callbacks, ALL_MCP_BRIDGES);
            return ToolFamilyResolution.empty();
        }
        try {
            scheduleAgentMcpConnections(agent, allowedServers);
            Set<String> connectedServers =
                    McpClientService.INSTANCE.filterConnectedServers(allowedServers);
            if (connectedServers.isEmpty()) {
                if (log.isDebugEnabled()) {
                    log.debug("MCP resolve: no connected servers among {} allowed, retaining execution bridges",
                            allowedServers.size());
                }
                retainAllowedMcpBridges(callbacks);
                return new ToolFamilyResolution(0, true, Set.of());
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
            retainAllowedMcpBridges(callbacks);
            return new ToolFamilyResolution(0, true, Set.of());
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
            retainAllowedMcpBridges(callbacks);
            return new ToolFamilyResolution(0, true, Set.of());
        }
    }

    /** 保留 mcp_call / mcp_help / mcp_status，移除已废弃的 mcp_search 等占位。 */
    private static void retainAllowedMcpBridges(List<ToolCallback> callbacks) {
        ToolResolverOps.removeNamedTool(callbacks, "mcp_search");
    }

    /** 当前 agent 可见且策略放行的 MCP server（经 {@link Agent#assets()} 计算）。 */
    public static Set<String> resolveAllowedServersForAgent(AgentInfo agent) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return Set.of();
        }
        Set<String> allowed = new HashSet<>();
        for (McpResource resource : Avatar.assetsFor(agent).mcps()) {
            allowed.add(resource.name());
        }
        return allowed;
    }

    /** 将 agent 可见的 MCP 写入运行时并异步调度连接，不阻塞 resolve 线程。 */
    private static void scheduleAgentMcpConnections(AgentInfo agent, Set<String> allowedServers) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return;
        }
        for (McpResource resource : Avatar.assetsFor(agent).mcps()) {
            if (!allowedServers.contains(resource.name())) {
                continue;
            }
            McpRuntimeRegistry.applyScopedMcp(resource);
            McpRuntimeRegistry.ensureConnected(resource);
        }
    }
}
