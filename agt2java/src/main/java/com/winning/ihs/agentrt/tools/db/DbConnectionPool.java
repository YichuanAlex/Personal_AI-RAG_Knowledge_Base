package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
    * DB connection pool manager — caches HikariCP DataSource instances per named datasource
    * Extracted from DbQueryTool
 */
class DbConnectionPool {

    /** 连接池缓存 — 按数据源名称缓存 HikariDataSource 实例 */
    private static final Map<String, HikariDataSource> poolCache = new ConcurrentHashMap<>();

    /**
        * Get or create a HikariCP connection pool for a named datasource
     */
    static HikariDataSource getOrCreatePool(String poolKey, DatasourceConfig config) {
        return poolCache.computeIfAbsent(poolKey, k -> {
            HikariConfig hikariConfig = new HikariConfig();
            String jdbcUrl = config.getJdbcUrl();
            if (jdbcUrl == null || jdbcUrl.isBlank()) {
                jdbcUrl = "jdbc:postgresql://" + config.getHost() + ":" + config.getPort()
                        + "/" + config.getDatabase();
            }
            hikariConfig.setJdbcUrl(jdbcUrl);
            if (config.getDriverClassName() != null && !config.getDriverClassName().isBlank()) {
                hikariConfig.setDriverClassName(config.getDriverClassName());
            }
            hikariConfig.setUsername(config.getUser());
            hikariConfig.setPassword(config.getPassword());
            hikariConfig.setMaximumPoolSize(5);
            hikariConfig.setMinimumIdle(1);
            hikariConfig.setConnectionTimeout(AgentRTProp.INSTANCE.getStability().getDbConnectionTimeout());
            hikariConfig.setIdleTimeout(300000);
            hikariConfig.setMaxLifetime(1200000);
            hikariConfig.setPoolName("agentrt-dbquery-" + poolKey.replace(':', '-'));
            return new HikariDataSource(hikariConfig);
        });
    }

    static void evict(String poolKey) {
        if (poolKey == null || poolKey.isBlank()) {
            return;
        }
        HikariDataSource removed = poolCache.remove(poolKey);
        if (removed != null) {
            try {
                removed.close();
            } catch (Exception ignored) {
                /* ignore */
            }
        }
    }

    /**
     * 关闭并清空所有动态创建的连接池 — 供应用关闭时回收。
     * 每个 HikariDataSource 持有 TCP 连接 + 后台线程，应用退出前必须显式关闭，
     * 否则不会随主数据源（Spring 托管）一起被自动回收。
     */
    static void closeAll() {
        poolCache.values().forEach(ds -> {
            try {
                ds.close();
            } catch (Exception ignored) {
                /* ignore */
            }
        });
        poolCache.clear();
    }
}