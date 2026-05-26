package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 记忆存储工厂 — 与 TS memory/MemoryFactory.ts 1:1 对应。
 * standalone → FileMemoryStore（deployment.standalone.memoryDir）；
 * cluster 且配置 memory/db 数据源 → PgMemoryStoreAdapter；
 * memory.enabled === false → NullMemoryStore。
 */
public class MemoryFactory {

    private static final Logger log = LoggerFactory.getLogger(MemoryFactory.class);

    static final String DEFAULT_MEMORY_DIR = ".run/data/memory";

    private static volatile MemoryStore _store;

    /** 测试或热重载时清空缓存 */
    public static void reset() {
        _store = null;
    }

    public static MemoryStore get(AgentRTProp properties, MemoryService memoryService) {
        if (_store != null) return _store;
        return create(properties, memoryService);
    }

    public static MemoryStore get() {
        return get(AgentRTProp.INSTANCE, MemoryService.INSTANCE);
    }

    public static MemoryStore create(AgentRTProp properties, MemoryService memoryService) {
        if (_store != null) return _store;

        if (!isMemoryEnabled(properties)) {
            log.info("memory disabled by config");
            _store = new NullMemoryStore();
            return _store;
        }

        String mode = properties.getDeployment() != null
                ? properties.getDeployment().getMode()
                : "standalone";
        if ("cluster".equals(mode)) {
            var cluster = properties.getDeployment().getCluster();
            boolean hasMemoryDs = cluster != null
                    && (cluster.get("memory") != null || cluster.get("db") != null);
            if (!hasMemoryDs) {
                log.warn("cluster mode but no memory datasource (cluster.memory or cluster.db), falling back to file store");
                _store = createFileStore(properties);
                return _store;
            }
            if (memoryService == null) {
                log.warn("PgMemoryStore requested but MemoryService unavailable, falling back to file store");
                _store = createFileStore(properties);
                return _store;
            }
            log.info("creating PgMemoryStoreAdapter");
            _store = new PgMemoryStoreAdapter(memoryService);
            return _store;
        }

        _store = createFileStore(properties);
        return _store;
    }

    /** 与 TS config.memory?.enabled !== false 一致：仅显式 false 时关闭 */
    static boolean isMemoryEnabled(AgentRTProp properties) {
        return properties.getMemory() == null || properties.getMemory().isEnabled();
    }

    static Path resolveMemoryBaseDir(AgentRTProp properties) {
        String memoryDir = DEFAULT_MEMORY_DIR;
        if (properties.getDeployment() != null) {
            var standalone = properties.getDeployment().getStandalone();
            if (standalone != null) {
                Object configured = standalone.get("memoryDir");
                if (configured != null && !String.valueOf(configured).isBlank()) {
                    memoryDir = String.valueOf(configured);
                }
            }
        }
        Path path = Path.of(memoryDir);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        String configRoot = System.getenv("AGENTRT_CONFIG");
        if (configRoot != null && !configRoot.isBlank()) {
            Path root = Path.of(configRoot);
            if (Files.isRegularFile(root)) {
                root = root.getParent();
            }
            if (root != null) {
                return root.resolve(path).normalize();
            }
        }
        return Path.of(System.getProperty("user.dir")).resolve(path).normalize();
    }

    private static MemoryStore createFileStore(AgentRTProp properties) {
        Path baseDir = resolveMemoryBaseDir(properties);
        try {
            Files.createDirectories(baseDir);
        } catch (Exception e) {
            log.warn("Failed to create memory base dir: " + e.getMessage());
        }
        log.info("creating FileMemoryStore", Map.of("baseDir", baseDir.toString()));
        return new FileMemoryStore(baseDir);
    }

    private static class NullMemoryStore implements MemoryStore {
        @Override public Memory get(String d, String u, String p) { return null; }
        @Override public Memory write(String d, String u, String p, String c) { return null; }
        @Override public Memory append(String d, String u, String p, String c) { return null; }
        @Override public void remove(String d, String u, String p) {}
        @Override public List<Memory> search(String q, String d, String u, int m, double s) { return List.of(); }
        @Override public List<String> listPaths(String d, String u) { return List.of(); }
    }

    private static class PgMemoryStoreAdapter implements MemoryStore {
        private final MemoryService memoryService;

        PgMemoryStoreAdapter(MemoryService memoryService) {
            this.memoryService = memoryService;
        }

        @Override public Memory get(String d, String u, String p) { return memoryService.get(d, u, p); }
        @Override public Memory write(String d, String u, String p, String c) { return memoryService.write(d, u, p, c); }
        @Override public Memory append(String d, String u, String p, String c) { return memoryService.append(d, u, p, c); }
        @Override public void remove(String d, String u, String p) { memoryService.remove(d, u, p); }
        @Override public List<Memory> search(String q, String d, String u, int m, double s) {
            return memoryService.search(q, d, u, m, s);
        }
        @Override public List<String> listPaths(String d, String u) { return memoryService.listPaths(d, u); }
    }
}
