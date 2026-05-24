package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * DB configuration loader — handles db_connection.yaml discovery and validation.
 * Extracted from DbQueryTool.
 */
class DbConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(DbConfigLoader.class);
    private static final String DB_CONFIG_FILENAME = "db_connection.yaml";

    /**
     * 是否存在可用的 db_connection.yaml 配置（对齐 TS DbQueryTool.hasConfig 语义）。
     * 规则：在启用 bundle 下查找 db_connection.yaml，并校验至少一个有效数据源。
     */
    static boolean hasConfig() {
        Optional<Path> configPathOpt = findDbConfigPath();
        if (configPathOpt.isEmpty()) {
            return false;
        }
        try {
            Map<String, Object> root = loadYaml(configPathOpt.get());
            Object datasourcesObj = root.get("datasources");
            if (!(datasourcesObj instanceof Map<?, ?> dsMap) || dsMap.isEmpty()) {
                return false;
            }
            for (Map.Entry<?, ?> entry : dsMap.entrySet()) {
                if (!(entry.getValue() instanceof Map<?, ?> ds)) continue;
                if (isDatasourceValid(ds)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("db_query config check failed: {}", e.getMessage());
            return false;
        }
    }

    static Optional<Path> findDbConfigPath() {
        List<Path> candidates = new ArrayList<>();
        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled() || bundle.getPath() == null || bundle.getPath().isBlank()) continue;
            Path bundlePath = Path.of(bundle.getPath());
            candidates.add(bundlePath.resolve("dbs").resolve(DB_CONFIG_FILENAME));
            candidates.add(bundlePath.resolve(DB_CONFIG_FILENAME));
        }
        candidates.sort(Comparator.comparing(Path::toString));
        for (Path candidate : candidates) {
            if (Files.exists(candidate) && Files.isRegularFile(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> loadYaml(Path path) throws Exception {
        try (InputStream in = Files.newInputStream(path)) {
            Object obj = new Yaml().load(in);
            if (obj instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            return Map.of();
        }
    }

    static boolean isDatasourceValid(Map<?, ?> ds) {
        Object enabledObj = ds.get("enabled");
        if (enabledObj instanceof Boolean b && !b) return false;
        String host = stringVal(ds.get("host"));
        String database = stringVal(ds.get("database"));
        String username = stringVal(ds.get("username"));
        if (username == null || username.isBlank()) {
            username = stringVal(ds.get("user"));
        }
        return host != null && !host.isBlank()
                && database != null && !database.isBlank()
                && username != null && !username.isBlank();
    }

    static String stringVal(Object obj) {
        return obj == null ? null : String.valueOf(obj).trim();
    }
}