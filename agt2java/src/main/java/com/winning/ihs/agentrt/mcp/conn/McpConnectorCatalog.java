package com.winning.ihs.agentrt.mcp.conn;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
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
        return profile(serverId, AgentRTProp.INSTANCE.getMcp().get(serverId));
    }

    /**
     * 显式传入 McpConfig 的重载 — 优先用 dgspace 扫描得到的 McpResource.config()
     * （Avatar.assetsFor），避免依赖懒加载的 AgentRTProp.mcp。
     */
    public Optional<McpConnectorProfile> profile(String serverId, McpConfig config) {
        Map<String, String> defaults = config != null && config.getEnvironment() != null
                ? new LinkedHashMap<>(config.getEnvironment())
                : Map.of();
        boolean builtin = BuiltinMcpIds.isBuiltin(serverId);
        String displayName = resolveDisplayName(serverId, config, builtin);
        String desc = resolveDescription(serverId, config, builtin);
        return Optional.of(new McpConnectorProfile(
                serverId,
                displayName,
                desc,
                defaults,
                config != null ? config.getUrl() : "",
                formType(serverId)
        ));
    }

    /** 优先 mcp.yaml 的 name → builtin 硬编码默认 → serverId */
    private static String resolveDisplayName(String serverId, McpConfig config, boolean builtin) {
        if (config != null && config.getName() != null && !config.getName().isBlank()) {
            return config.getName();
        }
        return builtin ? displayName(serverId) : serverId;
    }

    /** 描述位显示 type 分类标签：Local / Remote / Builtin（首字母大写）。 */
    private static String resolveDescription(String serverId, McpConfig config, boolean builtin) {
        String type = config != null && config.getType() != null && !config.getType().isBlank()
                ? config.getType() : "local";
        return type.substring(0, 1).toUpperCase() + type.substring(1).toLowerCase();
    }

    private static String displayName(String id) {
        return switch (id) {
            case BuiltinMcpIds.TDX -> "通达信 TDX";
            case BuiltinMcpIds.IMG -> "图片识别";
            case BuiltinMcpIds.TFS -> "TFS";
            case BuiltinMcpIds.MAIL -> "邮件 (IMAP/SMTP)";
            default -> id;
        };
    }

    private static String description(String id) {
        return switch (id) {
            case BuiltinMcpIds.TDX -> "行情 / F10 / 问达";
            case BuiltinMcpIds.IMG -> "OCR / 多模态识图";
            case BuiltinMcpIds.TFS -> "工作项 / Git / PR";
            case BuiltinMcpIds.MAIL -> "邮件读取 / 发送";
            default -> "";
        };
    }

    private static String formType(String id) {
        return id;
    }
}
