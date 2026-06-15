package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 列出数字空间数据源并合并工作区选中/连接状态 */
public final class DatasourceService {

    private DatasourceService() {}

    public static Map<String, Object> listForWorkspace(String sessionId) {
        if (sessionId != null && !sessionId.isBlank() && WorkspaceDbService.INSTANCE != null) {
            WorkspaceDbService.INSTANCE.syncCurrentWorkspaceToSession(sessionId);
        }
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("items", List.of());
            empty.put("count", 0);
            empty.put("current", "");
            empty.put("activeDatasourceId", "");
            return empty;
        }
        String workspaceKey = WorkspaceDbService.currentWorkspaceKey();
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        String activeId = ws != null ? ws.getActiveDatasourceId(workspaceKey) : "";
        List<Map<String, Object>> items = new ArrayList<>();
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        for (String name : scope.datasources().keySet()) {
            DatasourceConfig cfg = scope.datasources().get(name);
            DbDialect.Type dialect = DbDialect.detect(cfg);
            boolean selected = name.equals(activeId);
            WorkspaceDbConnectionContext connCtx = ws != null ? ws.getConnection(workspaceKey, name) : null;
            boolean connected = connCtx != null && connCtx.isConnected();
            DbHealthService.HealthEntry health = DbHealthService.probe(scope, name, false);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "db");
            row.put("id", name);
            row.put("name", name);
            row.put("description", scope.purposes().get(name));
            row.put("dialect", DbDialect.label(dialect));
            row.put("status", resolveStatus(selected, connected, health));
            row.put("sessionEnabled", selected);
            row.put("latency_ms", health.latencyMs());
            row.put("domains", index.domainCount(name));
            row.put("tables", index.tableCount(name));
            row.put("auth", authMap(cfg));
            items.add(row);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("count", items.size());
        payload.put("current", activeId != null ? activeId : "");
        payload.put("activeDatasourceId", activeId != null ? activeId : "");
        payload.put("schema_catalog_loaded", SchemaPathResolver.hasAnySchemaFiles(scope));
        return payload;
    }

    private static Map<String, Object> authMap(DatasourceConfig cfg) {
        Map<String, Object> auth = new LinkedHashMap<>();
        String jdbcUrl = cfg.getJdbcUrl();
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            jdbcUrl = "jdbc:postgresql://" + cfg.getHost() + ":" + cfg.getPort() + "/" + cfg.getDatabase();
        }
        auth.put("jdbcUrl", jdbcUrl);
        auth.put("username", cfg.getUser() != null ? cfg.getUser() : "");
        auth.put("password", cfg.getPassword() != null ? cfg.getPassword() : "");
        auth.put("driverClassName", cfg.getDriverClassName() != null ? cfg.getDriverClassName() : "");
        auth.put("connectionTimeoutMs", "5000");
        return auth;
    }

    private static String resolveStatus(
            boolean selected,
            boolean connected,
            DbHealthService.HealthEntry health) {
        if (!selected) {
            return "unavailable";
        }
        if (connected) {
            return "available";
        }
        if ("available".equals(health.status())) {
            return "pending";
        }
        return "pending";
    }
}
