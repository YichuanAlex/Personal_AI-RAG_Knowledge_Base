package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;

import java.nio.file.Files;
import java.nio.file.Path;

/** dgspace/system/rest 路径解析 */
public final class RestResourcePaths {

    public static final String REST_ROOT = "rest";
    public static final String CONSUL_DIR = "consul";
    public static final String SWAGER_DIR = "swager";
    public static final String PARTITIONS_DIR = "partitions";

    private RestResourcePaths() {}

    public static Path restRoot(AgentRTProp props) {
        return DgSpacePathResolver.systemRepo(props).resolve(REST_ROOT).normalize();
    }

    public static Path consulRoot(AgentRTProp props) {
        return restRoot(props).resolve(CONSUL_DIR);
    }

    public static Path swagerRoot(AgentRTProp props) {
        return restRoot(props).resolve(SWAGER_DIR);
    }

    public static Path partitionsIndex(AgentRTProp props) {
        return consulRoot(props).resolve("partitions-index.yaml");
    }

    public static Path consulPartitionFile(AgentRTProp props, String code) {
        return consulRoot(props).resolve(PARTITIONS_DIR).resolve(code + ".yaml");
    }

    public static Path swagerPartitionDir(AgentRTProp props, String code) {
        return swagerRoot(props).resolve(PARTITIONS_DIR).resolve(code);
    }

    public static boolean isCatalogPresent(AgentRTProp props) {
        Path consul = consulRoot(props).resolve(PARTITIONS_DIR);
        return Files.isDirectory(consul);
    }

    public static boolean hasPartitionCatalog(AgentRTProp props, String partitionCode) {
        Path partitionDir = swagerPartitionDir(props, partitionCode);
        if (!Files.isDirectory(partitionDir)) {
            return false;
        }
        try (var stream = Files.list(partitionDir)) {
            return stream.anyMatch(RestResourcePaths::isCatalogFile);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isCatalogFile(Path path) {
        return path != null && path.getFileName().toString().endsWith(".catalog.json");
    }
}
