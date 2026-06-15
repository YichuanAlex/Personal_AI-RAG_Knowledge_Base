package com.winning.ihs.agentrt.mcp.conn;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 内置 MCP 连接器 UI 描述 — 从 AgentRTProp / dgspace mcp.yaml 读取默认 environment。 */
@Service
public class McpConnectorCatalog {

    public static volatile McpConnectorCatalog INSTANCE;

    public McpConnectorCatalog() {
        INSTANCE = this;
    }

    public List<McpConnectorProfile> listBuiltin() {
        List<McpConnectorProfile> rows = new ArrayList<>();
        for (String id : BuiltinMcpIds.ALL) {
            profile(id).ifPresent(rows::add);
        }
        return rows;
    }

    public Optional<McpConnectorProfile> profile(String serverId) {
        if (!BuiltinMcpIds.isBuiltin(serverId)) {
            return Optional.empty();
        }
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(serverId);
        Map<String, String> defaults = config != null && config.getEnvironment() != null
                ? new LinkedHashMap<>(config.getEnvironment())
                : Map.of();
        return Optional.of(new McpConnectorProfile(
                serverId,
                displayName(serverId),
                description(serverId),
                defaults,
                config != null ? config.getUrl() : "",
                formType(serverId)
        ));
    }

    private static String displayName(String id) {
        return switch (id) {
            case BuiltinMcpIds.TDX -> "通达信 TDX";
            case BuiltinMcpIds.IMG -> "图片识别";
            case BuiltinMcpIds.TFS -> "TFS";
            default -> id;
        };
    }

    private static String description(String id) {
        return switch (id) {
            case BuiltinMcpIds.TDX -> "行情 / F10 / 问达";
            case BuiltinMcpIds.IMG -> "OCR / 多模态识图";
            case BuiltinMcpIds.TFS -> "工作项 / Git / PR";
            default -> "";
        };
    }

    private static String formType(String id) {
        return id;
    }
}
