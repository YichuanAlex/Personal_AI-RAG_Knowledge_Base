package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/** 数字空间 dbs/db_connection.yaml 解析辅助 */
public class DbConfigLoader {

    public static final String CONFIG_FILENAME = "db_connection.yaml";
    private static final Logger log = LoggerFactory.getLogger(DbConfigLoader.class);

    public static boolean hasConfig() {
        return DbScopeResolver.hasSystemConfig();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> loadYaml(Path path) throws Exception {
        try (InputStream in = Files.newInputStream(path)) {
            Object obj = new Yaml().load(in);
            if (obj instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            return Map.of();
        }
    }

    public static DatasourceConfig toDatasourceConfig(Map<?, ?> ds) {
        DatasourceConfig dc = new DatasourceConfig();
        String host = stringVal(ds.get("host"));
        if (host != null) dc.setHost(host);
        Object portObj = ds.get("port");
        if (portObj instanceof Number n) dc.setPort(n.intValue());
        String username = stringVal(ds.get("username"));
        if (username == null || username.isBlank()) {
            username = stringVal(ds.get("user"));
        }
        dc.setUser(username);
        String password = stringVal(ds.get("password"));
        if (password != null) dc.setPassword(password);
        String database = stringVal(ds.get("database"));
        if (database != null) dc.setDatabase(database);
        String url = stringVal(ds.get("url"));
        if (url != null) dc.setJdbcUrl(url);
        String driver = stringVal(ds.get("driver-class-name"));
        if (driver == null || driver.isBlank()) {
            driver = stringVal(ds.get("driverClassName"));
        }
        if (driver != null) dc.setDriverClassName(driver);
        return dc;
    }

    public static boolean isDatasourceValid(Map<?, ?> ds) {
        Object enabledObj = ds.get("enabled");
        if (enabledObj instanceof Boolean b && !b) return false;
        String username = stringVal(ds.get("username"));
        if (username == null || username.isBlank()) {
            username = stringVal(ds.get("user"));
        }
        if (username == null || username.isBlank()) {
            return false;
        }
        String url = stringVal(ds.get("url"));
        if (url != null && !url.isBlank()) {
            return true;
        }
        String host = stringVal(ds.get("host"));
        String database = stringVal(ds.get("database"));
        return host != null && !host.isBlank()
                && database != null && !database.isBlank();
    }

    static String stringVal(Object obj) {
        return obj == null ? null : String.valueOf(obj).trim();
    }

    /** @deprecated 启动时静态合并已废弃，运行时请用 {@link DbScopeResolver} */
    @Deprecated
    public static void mergeInto(AgentRTProp props) {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return;
        }
        Path systemDbs = DgSpacePathResolver.systemRepo(props).resolve("dbs").resolve(CONFIG_FILENAME);
        if (!Files.isRegularFile(systemDbs)) {
            return;
        }
        try {
            Map<String, Object> root = loadYaml(systemDbs);
            Object datasourcesObj = root.get("datasources");
            if (!(datasourcesObj instanceof Map<?, ?> dsMap) || dsMap.isEmpty()) {
                return;
            }
            for (Map.Entry<?, ?> entry : dsMap.entrySet()) {
                String name = String.valueOf(entry.getKey());
                if (!(entry.getValue() instanceof Map<?, ?> ds) || !isDatasourceValid(ds)) {
                    continue;
                }
                if (props.getDatasources().containsKey(name)) {
                    continue;
                }
                props.getDatasources().put(name, toDatasourceConfig(ds));
            }
            log.info("Loaded system dgspace datasources from {}: {}", systemDbs, props.getDatasources().keySet());
        } catch (Exception e) {
            log.warn("Failed to merge system dgspace db_connection.yaml: {}", e.getMessage());
        }
    }
}
