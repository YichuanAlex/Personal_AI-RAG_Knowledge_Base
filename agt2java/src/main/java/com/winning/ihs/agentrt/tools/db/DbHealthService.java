package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** 数据源健康探测 — 后台缓存 + 按需 refresh */
public final class DbHealthService {

    private static final Logger log = LoggerFactory.getLogger(DbHealthService.class);
    private static final int PROBE_TIMEOUT_SECONDS = 5;
    private static final long REFRESH_INTERVAL_SECONDS = 30;

    public record HealthEntry(
            String status,
            Long latencyMs,
            String error,
            Instant cachedAt
    ) {
        static HealthEntry unknown() {
            return new HealthEntry("unknown", null, null, null);
        }
    }

    /** poolKey (scopeKey:dsName) → health */
    private static final ConcurrentHashMap<String, HealthEntry> CACHE = new ConcurrentHashMap<>();
    private static final AtomicBoolean SCHEDULER_STARTED = new AtomicBoolean(false);
    private static volatile ScheduledExecutorService scheduler;

    private DbHealthService() {}

    public static void ensureStarted() {
        if (!isBackgroundProbeEnabled()) {
            return;
        }
        if (!SCHEDULER_STARTED.compareAndSet(false, true)) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "db-health-probe");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(DbHealthService::probeAllConfigured, 5, REFRESH_INTERVAL_SECONDS, TimeUnit.SECONDS);
        log.info("DbHealthService scheduler started (interval={}s)", REFRESH_INTERVAL_SECONDS);
    }

    /** 单测 / 显式关闭时禁用后台定时探测，避免 mvn test 连真实库或拖慢退出 */
    static boolean isBackgroundProbeEnabled() {
        if (Boolean.getBoolean("agentrt.db.health.background.disable")) {
            return false;
        }
        if (System.getProperty("surefire.test.class.path") != null) {
            return false;
        }
        return true;
    }

    public static HealthEntry getCached(String poolKey) {
        ensureStarted();
        return CACHE.getOrDefault(poolKey, HealthEntry.unknown());
    }

    public static HealthEntry probe(DbScopeResult scope, String dsName, boolean force) {
        ensureStarted();
        if (scope == null || dsName == null || !scope.datasources().containsKey(dsName)) {
            return HealthEntry.unknown();
        }
        String poolKey = scope.scopeKey() + ":" + dsName;
        if (!force) {
            HealthEntry cached = CACHE.get(poolKey);
            if (cached != null && cached.cachedAt() != null) {
                return cached;
            }
            return HealthEntry.unknown();
        }
        HealthEntry fresh = doProbe(scope, dsName, poolKey);
        CACHE.put(poolKey, fresh);
        return fresh;
    }

    public static HealthEntry probeWithConfig(
            String scopeKey,
            String dsName,
            DatasourceConfig cfg,
            boolean force) {
        ensureStarted();
        if (cfg == null || dsName == null || dsName.isBlank()) {
            return HealthEntry.unknown();
        }
        String poolKey = scopeKey + ":" + dsName;
        if (force) {
            DbConnectionPool.evict(poolKey);
        }
        HealthEntry fresh = doProbeConfig(cfg, poolKey);
        CACHE.put(poolKey, fresh);
        return fresh;
    }

    public static String cachedBadge(String dsName) {
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (scope == null || dsName == null) {
            return DbToolSupport.isZh() ? "未知" : "unknown";
        }
        String poolKey = scope.scopeKey() + ":" + dsName;
        HealthEntry entry = getCached(poolKey);
        boolean zh = DbToolSupport.isZh();
        if ("available".equals(entry.status())) {
            return zh ? "可用" : "available";
        }
        if ("unavailable".equals(entry.status())) {
            return zh ? "不可用" : "unavailable";
        }
        return zh ? "未知" : "unknown";
    }

    public static Map<String, Object> buildStatusPayload(DbScopeResult scope, String filterDs, boolean refresh) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("current", scope.effectiveName());
        var list = new java.util.ArrayList<Map<String, Object>>();
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        for (String name : scope.datasources().keySet()) {
            if (filterDs != null && !filterDs.isBlank() && !filterDs.trim().equals(name)) {
                continue;
            }
            DatasourceConfig cfg = scope.datasources().get(name);
            DbDialect.Type dialect = DbDialect.detect(cfg);
            HealthEntry health = probe(scope, name, refresh);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", name);
            item.put("dialect", DbDialect.label(dialect));
            item.put("status", health.status());
            item.put("latency_ms", health.latencyMs());
            item.put("cached_at", health.cachedAt() != null ? health.cachedAt().toString() : null);
            item.put("error", sanitizeError(health.error()));
            item.put("selected", name.equals(scope.effectiveName()));
            item.put("domains", index.domainCount(name));
            item.put("tables", index.tableCount(name));
            String purpose = scope.purposes().get(name);
            if (purpose != null && !purpose.isBlank()) {
                item.put("purpose", purpose);
            }
            list.add(item);
        }
        body.put("datasources", list);
        body.put("schema_catalog_loaded", SchemaPathResolver.hasAnySchemaFiles(scope));
        return body;
    }

    private static void probeAllConfigured() {
        try {
            DbScopeResult scope = DbScopeResolver.resolveForRequest();
            if (!scope.hasAny()) {
                return;
            }
            for (String name : scope.datasources().keySet()) {
                probe(scope, name, true);
            }
        } catch (Exception e) {
            log.debug("Background db health probe skipped: {}", e.getMessage());
        }
    }

    private static HealthEntry doProbe(DbScopeResult scope, String dsName, String poolKey) {
        DatasourceConfig cfg = scope.datasources().get(dsName);
        return doProbeConfig(cfg, poolKey);
    }

    private static HealthEntry doProbeConfig(DatasourceConfig cfg, String poolKey) {
        if (cfg == null) {
            return HealthEntry.unknown();
        }
        DbDialect.Type dialect = DbDialect.detect(cfg);
        long start = System.currentTimeMillis();
        try {
            DataSource ds = DbConnectionPool.getOrCreatePool(poolKey, cfg);
            try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.setQueryTimeout(PROBE_TIMEOUT_SECONDS);
                try (var rs = stmt.executeQuery(DbDialect.probeSql(dialect))) {
                    rs.next();
                }
            }
            long latency = System.currentTimeMillis() - start;
            return new HealthEntry("available", latency, null, Instant.now());
        } catch (Exception e) {
            long latency = System.currentTimeMillis() - start;
            return new HealthEntry("unavailable", latency, e.getMessage(), Instant.now());
        }
    }

    static String sanitizeError(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.replaceAll("(?i)(password|pwd|user(id)?=)[^\\s,;]+", "$1***");
    }

    public static void invalidateAll() {
        CACHE.clear();
        shutdownScheduler();
    }

    static void shutdownScheduler() {
        ScheduledExecutorService s = scheduler;
        if (s != null) {
            s.shutdownNow();
        }
        scheduler = null;
        SCHEDULER_STARTED.set(false);
    }
}
