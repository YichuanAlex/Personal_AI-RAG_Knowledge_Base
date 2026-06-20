package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;

import java.nio.file.Files;
import java.nio.file.Path;

/** dgspace/system/rest 路径解析 */
public final class RestResourcePaths {

    public static final String REST_ROOT = "rest";

    private RestResourcePaths() {}

    public static Path restRoot(AgentRTProp props) {
        Path system = DgSpacePaths.systemRepo(props);
        return system == null ? null : system.resolve(REST_ROOT);
    }

    public static Path partitionsIndex(AgentRTProp props) {
        return restRoot(props).resolve("partitions-index.yaml");
    }

    public static Path consulPartitionFile(AgentRTProp props, String code) {
        return restRoot(props).resolve(code).resolve("partition.yaml");
    }

    public static Path swagerPartitionDir(AgentRTProp props, String code) {
        return restRoot(props).resolve(code);
    }

    public static boolean isCatalogPresent(AgentRTProp props) {
        return Files.isDirectory(restRoot(props));
    }
}
