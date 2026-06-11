package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.bundle.BundleMcpLoader;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 从 {@code agents/{id}/.agent/mcp/mcp.yaml} 注册 MCP 到 {@link AgentRTProp} 并尝试连接。
 */
public final class AgentDgSpaceMcpRegistrar {

    private static final Logger log = LoggerFactory.getLogger(AgentDgSpaceMcpRegistrar.class);

    private AgentDgSpaceMcpRegistrar() {
    }

    public static List<String> registerFromAgentDir(Path agentDir, String agentDirId) {
        if (agentDir == null || agentDirId == null || agentDirId.isBlank()) {
            return List.of();
        }
        Path catalog = agentDir.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR).resolve("mcp/mcp.yaml");
        if (!Files.isRegularFile(catalog)) {
            return List.of();
        }
        List<String> registered = new ArrayList<>();
        String bundleId = "agent-" + agentDirId.trim();
        for (BundleMcpLoader.McpResource resource : BundleMcpLoader.scanMcpCatalog(catalog, bundleId, 0)) {
            McpRuntimeRegistry.applyScopedMcp(resource);
            registered.add(resource.name());
            log.info("Registered agent MCP {} from {} (bundle={})", resource.name(), catalog, bundleId);
        }
        return List.copyOf(registered);
    }

    public static void connectRegisteredServers(List<String> serverNames) {
        if (serverNames == null || serverNames.isEmpty() || McpClientService.INSTANCE == null) {
            return;
        }
        for (String name : serverNames) {
            var config = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getMcp().get(name);
            if (config == null) {
                continue;
            }
            McpRuntimeRegistry.ensureConnected(
                    new BundleMcpLoader.McpResource(name, config, "agent-catalog", 0));
        }
    }
}
