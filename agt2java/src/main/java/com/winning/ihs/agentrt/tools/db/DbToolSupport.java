package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.LinkedHashMap;
import java.util.Map;

/** 四 DB 工具共用的 scope / datasource 解析与结构化返回 */
public final class DbToolSupport {

    private DbToolSupport() {}

    public static DbScopeResult requireScope() {
        return DbScopeResolver.resolveForRequest();
    }

    public static String resolveDatasource(DbScopeResult scope, String explicit) {
        if (scope == null || !scope.hasAny()) {
            return null;
        }
        if (explicit != null && !explicit.isBlank()) {
            String name = explicit.trim();
            if (scope.datasources().containsKey(name)) {
                return name;
            }
            return null;
        }
        return scope.resolveName(null);
    }

    public static String resolveDatasourceOrError(DbScopeResult scope, String explicit) {
        if (scope == null || !scope.hasAny()) {
            return null;
        }
        if (explicit != null && !explicit.isBlank()) {
            String name = explicit.trim();
            if (!scope.datasources().containsKey(name)) {
                return null;
            }
            return name;
        }
        return scope.resolveName(null);
    }

    public static void persistDatasourcePreference(String explicit) {
        if (explicit == null || explicit.isBlank()) {
            return;
        }
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId != null && !sessionId.isBlank()) {
            DbSessionPreference.applyFromPrompt(sessionId, explicit.trim());
        }
    }

    public static boolean isZh() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage());
    }

    public static Map<String, Object> ok(String title, Map<String, Object> metadata, String output) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("title", title);
        if (metadata != null && !metadata.isEmpty()) {
            result.put("metadata", metadata);
        }
        result.put("output", output != null ? output : "");
        return result;
    }

    public static Map<String, Object> error(String message) {
        return Map.of("error", message, "output", message);
    }

    public static String datasourceNotFound(String name, DbScopeResult scope) {
        boolean zh = isZh();
        if (zh) {
            return "数据源 \"" + name + "\" 不存在。可用: " + scope.datasources().keySet();
        }
        return "Datasource \"" + name + "\" not found. Available: " + scope.datasources().keySet();
    }
}
