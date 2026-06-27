package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.Map;

/**
 * dbs_create 工具 — 在当前调用方自己 .agent/dbs/db_connection.yaml 聚合文件中追加一个数据源声明。
 *
 * <p>读现有 db_connection.yaml → 在 {@code datasources:} 下追加新数据源条目 → 写回 → 热加载。
 * 保留既有数据源。仅普通 dgspace 智能体/分身可用。
 */
public class DbsCreateTool extends BundleAssetCreateToolBase {

    public static volatile DbsCreateTool INSTANCE;
    public static final String TOOL_ID = "dbs_create";

    public DbsCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Append a new datasource to your own .agent/dbs/db_connection.yaml and hot-reload. "
                + "Inserts under `datasources:` preserving existing entries. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "name": {"type": "string", "description": "Datasource name (key under datasources:)."},
                    "purpose": {"type": "string", "description": "Purpose description."},
                    "url": {"type": "string", "description": "JDBC url, e.g. jdbc:oracle:thin:@//host:port/sid."},
                    "driverClass": {"type": "string", "description": "JDBC driver class."},
                    "username": {"type": "string", "description": "DB username."},
                    "password": {"type": "string", "description": "DB password."},
                    "host": {"type": "string", "description": "Host.", "required": false},
                    "port": {"type": "integer", "description": "Port.", "required": false},
                    "database": {"type": "string", "description": "Database/sid name.", "required": false},
                    "enabled": {"type": "boolean", "description": "Default true.", "required": false}
                  },
                  "required": ["name", "url", "driverClass", "username"]
                }
                """);
    }

    @Tool(name = "dbs_create", description = "Append a new datasource to your own .agent/dbs/db_connection.yaml and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Datasource name (key under datasources:)") String name,
            @ToolParam(description = "Purpose description", required = false) String purpose,
            @ToolParam(description = "JDBC url") String url,
            @ToolParam(description = "JDBC driver class") String driverClass,
            @ToolParam(description = "DB username") String username,
            @ToolParam(description = "DB password", required = false) String password,
            @ToolParam(description = "Host", required = false) String host,
            @ToolParam(description = "Port", required = false) Integer port,
            @ToolParam(description = "Database/sid name", required = false) String database,
            @ToolParam(description = "Default true", required = false) Boolean enabled) {

        log.info("=== Tool call: dbs_create === name={} caller={}", name, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        if (isBlank(name) || isBlank(url) || isBlank(driverClass) || isBlank(username)) {
            return fail("name/url/driverClass/username 不能为空");
        }
        Map<String, Object> idErr = validateId(name);
        if (idErr != null) return idErr;

        String entry = renderEntry(name.trim(), purpose, url.trim(), driverClass.trim(),
                username.trim(), password, host, port, database, enabled == null || enabled);

        String relPath = "dbs/db_connection.yaml";
        try {
            Path file = scope.resolve(relPath);
            String existing = readText(file);
            String updated;
            if (existing == null || existing.isBlank()) {
                updated = "default: " + name.trim() + "\n\ndatasources:\n" + entry;
            } else if (containsLine(existing, "datasources:")) {
                updated = insertAfterLine(existing, "datasources:", entry);
            } else {
                updated = existing + "\ndatasources:\n" + entry;
            }
            writeText(file, updated);
            reload();
            Map<String, Object> out = ok(scope, relPath, file);
            out.put("datasourceName", name.trim());
            return out;
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("dbs_create failed: name={} {}", name, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }

    private static String renderEntry(String name, String purpose, String url, String driverClass,
                                       String username, String password, String host, Integer port,
                                       String database, boolean enabled) {
        StringBuilder sb = new StringBuilder();
        sb.append("  ").append(name).append(":\n");
        if (!isBlank(purpose)) {
            sb.append("    purpose: ").append(escYaml(purpose.trim())).append("\n");
        }
        sb.append("    enabled: ").append(enabled).append("\n");
        sb.append("    driver-class-name: ").append(driverClass).append("\n");
        sb.append("    url: ").append(url).append("\n");
        if (!isBlank(host)) {
            sb.append("    host: ").append(host.trim()).append("\n");
        }
        if (port != null) {
            sb.append("    port: ").append(port).append("\n");
        }
        if (!isBlank(database)) {
            sb.append("    database: ").append(database.trim()).append("\n");
        }
        sb.append("    username: ").append(username).append("\n");
        if (!isBlank(password)) {
            sb.append("    password: \"").append(password.replace("\"", "\\\"")).append("\"\n");
        }
        return sb.toString();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
