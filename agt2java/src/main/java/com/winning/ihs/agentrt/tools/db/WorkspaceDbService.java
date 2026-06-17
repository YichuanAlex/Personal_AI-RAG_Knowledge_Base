package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工作区级数据源选中与连接凭据 — 按 directory + userId 隔离，新会话继承。
 */
@Service
public class WorkspaceDbService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceDbService.class);

    public static volatile WorkspaceDbService INSTANCE;

    private final ConcurrentHashMap<String, String> activeDatasourceByWorkspace = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WorkspaceDbConnectionContext> connectionByWorkspace = new ConcurrentHashMap<>();

    public WorkspaceDbService() {
        INSTANCE = this;
    }

    public static String workspaceKey(String directory, String userId) {
        String dir = directory != null ? directory.trim() : "";
        String uid = userId != null && !userId.isBlank() ? userId.trim() : "usr_default";
        return dir + "|" + uid;
    }

    public static String currentWorkspaceKey() {
        return workspaceKey(RequestCtx.sessionDirectory(), RequestCtx.currentUserId());
    }

    private static String connectionKey(String workspaceKey, String datasourceId) {
        return workspaceKey + "|" + datasourceId;
    }

    public String getActiveDatasourceId(String workspaceKey) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return "";
        }
        return activeDatasourceByWorkspace.getOrDefault(workspaceKey, "");
    }

    public boolean hasActiveDatasource(String workspaceKey) {
        String id = getActiveDatasourceId(workspaceKey);
        return id != null && !id.isBlank();
    }

    public void setActiveDatasource(String workspaceKey, String datasourceId) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return;
        }
        if (datasourceId == null || datasourceId.isBlank()) {
            activeDatasourceByWorkspace.remove(workspaceKey);
        } else {
            activeDatasourceByWorkspace.put(workspaceKey, datasourceId.trim());
        }
    }

    public WorkspaceDbConnectionContext getConnection(String workspaceKey, String datasourceId) {
        if (workspaceKey == null || datasourceId == null || datasourceId.isBlank()) {
            return null;
        }
        WorkspaceDbConnectionContext ctx = connectionByWorkspace.get(connectionKey(workspaceKey, datasourceId));
        if (ctx == null || !ctx.isConnected()) {
            return null;
        }
        return ctx;
    }

    public boolean hasConnectedDatasource(String workspaceKey) {
        String active = getActiveDatasourceId(workspaceKey);
        if (active.isBlank()) {
            return false;
        }
        return getConnection(workspaceKey, active) != null;
    }

    public Map<String, String> status(String workspaceKey) {
        Map<String, String> out = new LinkedHashMap<>();
        String active = getActiveDatasourceId(workspaceKey);
        if (!active.isBlank()) {
            out.put("activeDatasourceId", active);
            WorkspaceDbConnectionContext ctx = getConnection(workspaceKey, active);
            if (ctx != null) {
                out.put("status", "connected");
                if (ctx.getUsername() != null && !ctx.getUsername().isBlank()) {
                    out.put("username", ctx.getUsername());
                }
            } else {
                out.put("status", "disconnected");
            }
        } else {
            out.put("status", "disconnected");
        }
        return out;
    }

    public Map<String, String> connect(String workspaceKey, Map<String, Object> body) throws Exception {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            throw new IllegalArgumentException("workspaceKey is required");
        }
        String datasourceId = readString(body, "datasourceId", "datasource", "id");
        if (datasourceId.isBlank()) {
            throw new IllegalArgumentException("datasourceId is required");
        }
        DbScopeResult scope = DbScopeResolver.resolve(null);
        if (!scope.datasources().containsKey(datasourceId)) {
            throw new IllegalArgumentException("Datasource not found: " + datasourceId);
        }
        DatasourceConfig base = scope.datasources().get(datasourceId);
        WorkspaceDbConnectionContext ctx = buildContextFromBody(body, datasourceId, base);
        if (!ctx.hasCredentials()) {
            throw new IllegalStateException("缺少连接凭据（jdbcUrl / username / password）");
        }
        DbHealthService.HealthEntry health = DbHealthService.probeWithConfig(
                scope.scopeKey(), datasourceId, ctx.toDatasourceConfig(), true);
        if (!"available".equals(health.status())) {
            String err = health.error() != null ? health.error() : "连接失败";
            throw new IllegalStateException(err);
        }
        ctx.setStatus("connected");
        ctx.setConnectedAt(System.currentTimeMillis());
        connectionByWorkspace.put(connectionKey(workspaceKey, datasourceId), ctx);
        log.info("Workspace DB connect ok: workspaceKey={} datasource={}", workspaceKey, datasourceId);
        return status(workspaceKey);
    }

    public void clearConnection(String workspaceKey, String datasourceId) {
        if (workspaceKey == null || datasourceId == null || datasourceId.isBlank()) {
            return;
        }
        connectionByWorkspace.remove(connectionKey(workspaceKey, datasourceId));
        DbScopeResult scope = DbScopeResolver.resolve(null);
        String poolKey = scope.scopeKey() + ":" + datasourceId.trim();
        DbConnectionPool.evict(poolKey);
    }

    public Map<String, Object> setDatasourceEnabled(String workspaceKey, String datasourceId, boolean enabled) {
        if (enabled) {
            DbScopeResult scope = DbScopeResolver.resolve(null);
            if (!scope.datasources().containsKey(datasourceId)) {
                throw new IllegalArgumentException("Datasource not found: " + datasourceId);
            }
            ensureConnected(workspaceKey, datasourceId, scope);
            setActiveDatasource(workspaceKey, datasourceId);
        } else if (datasourceId.equals(getActiveDatasourceId(workspaceKey))) {
            setActiveDatasource(workspaceKey, null);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeDatasourceId", getActiveDatasourceId(workspaceKey));
        out.put("sessionEnabled", enabled && datasourceId.equals(getActiveDatasourceId(workspaceKey)));
        return out;
    }

    private void ensureConnected(String workspaceKey, String datasourceId, DbScopeResult scope) {
        if (getConnection(workspaceKey, datasourceId) != null) {
            return;
        }
        DatasourceConfig base = scope.datasources().get(datasourceId);
        DbHealthService.HealthEntry health = DbHealthService.probeWithConfig(
                scope.scopeKey(), datasourceId, base, true);
        if ("available".equals(health.status())) {
            WorkspaceDbConnectionContext auto = contextFromConfig(datasourceId, base);
            auto.setStatus("connected");
            auto.setConnectedAt(System.currentTimeMillis());
            connectionByWorkspace.put(connectionKey(workspaceKey, datasourceId), auto);
            return;
        }
        throw new IllegalStateException("请先连接数据源");
    }

    public void syncToSession(String workspaceKey, String sessionId) {
        if (workspaceKey == null || workspaceKey.isBlank()
                || sessionId == null || sessionId.isBlank()) {
            return;
        }
        String active = getActiveDatasourceId(workspaceKey);
        if (active.isBlank()) {
            DbSessionPreference.setSelected(sessionId, null);
            return;
        }
        DbSessionPreference.setSelected(sessionId, active);
    }

    public void syncCurrentWorkspaceToSession(String sessionId) {
        syncToSession(currentWorkspaceKey(), sessionId);
    }

    public DatasourceConfig resolveEffectiveConfig(DbScopeResult scope, String datasourceName) {
        if (scope == null || datasourceName == null || datasourceName.isBlank()) {
            return null;
        }
        DatasourceConfig base = scope.datasources().get(datasourceName);
        if (base == null) {
            return null;
        }
        WorkspaceDbConnectionContext ctx = getConnection(currentWorkspaceKey(), datasourceName);
        if (ctx == null || !ctx.isConnected()) {
            return copyConfig(base);
        }
        return ctx.toDatasourceConfig();
    }

    public static DatasourceConfig copyConfig(DatasourceConfig base) {
        DatasourceConfig copy = new DatasourceConfig();
        copy.setHost(base.getHost());
        copy.setPort(base.getPort());
        copy.setUser(base.getUser());
        copy.setPassword(base.getPassword());
        copy.setDatabase(base.getDatabase());
        copy.setJdbcUrl(base.getJdbcUrl());
        copy.setDriverClassName(base.getDriverClassName());
        return copy;
    }

    private static WorkspaceDbConnectionContext contextFromConfig(String datasourceId, DatasourceConfig cfg) {
        WorkspaceDbConnectionContext ctx = new WorkspaceDbConnectionContext();
        ctx.setDatasourceId(datasourceId);
        ctx.setJdbcUrl(cfg.getJdbcUrl());
        ctx.setUsername(cfg.getUser());
        ctx.setPassword(cfg.getPassword());
        ctx.setDriverClassName(cfg.getDriverClassName());
        return ctx;
    }

    private static WorkspaceDbConnectionContext buildContextFromBody(
            Map<String, Object> body,
            String datasourceId,
            DatasourceConfig base) {
        WorkspaceDbConnectionContext ctx = contextFromConfig(datasourceId, base);
        if (body == null) {
            return ctx;
        }
        String jdbcUrl = readString(body, "jdbcUrl", "url");
        if (!jdbcUrl.isBlank()) {
            ctx.setJdbcUrl(jdbcUrl);
        }
        String username = readString(body, "username", "user");
        if (!username.isBlank()) {
            ctx.setUsername(username);
        }
        String password = readString(body, "password");
        if (!password.isBlank()) {
            ctx.setPassword(password);
        }
        String driver = readString(body, "driverClassName", "driver-class-name", "driver");
        if (!driver.isBlank()) {
            ctx.setDriverClassName(driver);
        }
        Object timeout = body.get("connectionTimeoutMs");
        if (timeout == null) {
            timeout = body.get("loginTimeoutMs");
        }
        if (timeout instanceof Number n) {
            ctx.setConnectionTimeoutMs(n.intValue());
        } else if (timeout != null) {
            try {
                ctx.setConnectionTimeoutMs(Integer.parseInt(String.valueOf(timeout).trim()));
            } catch (NumberFormatException ignored) {
                /* keep default */
            }
        }
        return ctx;
    }

    private static String readString(Map<String, Object> body, String... keys) {
        if (body == null) {
            return "";
        }
        for (String key : keys) {
            if (!body.containsKey(key)) {
                continue;
            }
            String value = String.valueOf(body.get(key));
            if (value != null && !value.isBlank() && !"null".equalsIgnoreCase(value)) {
                return value.trim();
            }
        }
        return "";
    }

    /**
     * 应用关闭时回收本包动态创建的连接池 + 清空工作区连接凭据。
     * DbConnectionPool 为静态缓存、非 Spring Bean，借本 @Service 生命周期统一触发批量关闭，
     * 否则动态 HikariDataSource（TCP 连接 + 后台线程）不会随应用退出被回收。
     */
    @PreDestroy
    public void shutdown() {
        connectionByWorkspace.clear();
        activeDatasourceByWorkspace.clear();
        DbConnectionPool.closeAll();
        log.info("WorkspaceDbService 关闭：已清空工作区连接并回收动态连接池");
    }
}
