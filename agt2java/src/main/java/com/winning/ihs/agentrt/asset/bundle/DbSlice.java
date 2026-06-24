package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** DB 资源切片 — {@code dbs/db_connection.yaml} 与 schema 文件路径。 */
public final class DbSlice {

    private final Path configFile;
    private final Map<String, DatasourceConfig> datasources;
    private final List<Path> schemaFiles;

    public DbSlice(Path configFile, Map<String, DatasourceConfig> datasources, List<Path> schemaFiles) {
        this.configFile = configFile;
        this.datasources = Map.copyOf(datasources);
        this.schemaFiles = List.copyOf(schemaFiles);
    }

    public static DbSlice empty() {
        return new DbSlice(null, Map.of(), List.of());
    }

    public Path configFile() { return configFile; }

    public Map<String, DatasourceConfig> datasources() { return datasources; }

    public List<Path> schemaFiles() { return schemaFiles; }
}
