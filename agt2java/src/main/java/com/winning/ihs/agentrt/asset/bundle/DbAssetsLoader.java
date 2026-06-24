package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.tools.db.DbConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 加载 bundle {@code dbs/db_connection.yaml} → {@link DbSlice}。 */
final class DbAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(DbAssetsLoader.class);

    private DbAssetsLoader() {}

    static DbSlice load(Path bundleRoot) {
        Path dbsRoot = bundleRoot.resolve(BundleAssetType.DBS.dirName());
        Path configFile = dbsRoot.resolve(DbConfigLoader.CONFIG_FILENAME);
        if (!Files.isRegularFile(configFile)) {
            return DbSlice.empty();
        }
        LinkedHashMap<String, DatasourceConfig> datasources = new LinkedHashMap<>();
        try {
            Map<String, Object> root = DbConfigLoader.loadYaml(configFile);
            Object datasourcesObj = root.get("datasources");
            if (datasourcesObj instanceof Map<?, ?> dsMap) {
                for (Map.Entry<?, ?> entry : dsMap.entrySet()) {
                    if (!(entry.getValue() instanceof Map<?, ?> ds)) {
                        continue;
                    }
                    if (!DbConfigLoader.isDatasourceValid(ds)) {
                        continue;
                    }
                    datasources.put(String.valueOf(entry.getKey()), DbConfigLoader.toDatasourceConfig(ds));
                }
            }
        } catch (Exception e) {
            log.warn("Failed to load db config {}: {}", configFile, e.getMessage());
        }
        return new DbSlice(configFile, Map.copyOf(datasources), collectSchemaFiles(dbsRoot));
    }

    private static List<Path> collectSchemaFiles(Path dbsRoot) {
        Path schemasDir = dbsRoot.resolve("schemas");
        if (!Files.isDirectory(schemasDir)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(schemasDir)) {
            stream.filter(Files::isRegularFile).sorted().forEach(files::add);
        } catch (IOException e) {
            log.warn("Failed to walk db schemas {}: {}", schemasDir, e.getMessage());
        }
        return List.copyOf(files);
    }
}
