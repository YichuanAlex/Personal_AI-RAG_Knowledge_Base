package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** dgspace/system/rest 路径解析 */
public final class RestResourcePaths {

    public static final String REST_ROOT = "rest";
    public static final String PARTITION_INDEX_FILE = "partitions-index.yaml";
    public static final String SYNC_INDEX_FILE = "sync-index.json";

    private RestResourcePaths() {}

    public static Path restRoot(AgentRTProp props) {
        return DgSpacePathResolver.systemRepo(props).resolve(REST_ROOT).normalize();
    }

    public static Path partitionsIndex(AgentRTProp props) {
        return restRoot(props).resolve(PARTITION_INDEX_FILE);
    }

    public static Path syncIndex(AgentRTProp props) {
        return restRoot(props).resolve(SYNC_INDEX_FILE);
    }

    public static Path consulPartitionFile(AgentRTProp props, String code) {
        return restRoot(props).resolve(code + ".yaml");
    }

    public static Path swagerPartitionDir(AgentRTProp props, String code) {
        return restRoot(props).resolve(code);
    }

    public static boolean isCatalogPresent(AgentRTProp props) {
        Path root = restRoot(props);
        if (!Files.isDirectory(root)) {
            return false;
        }
        try (Stream<Path> stream = Files.list(root)) {
            return stream.anyMatch(p -> isPartitionYaml(p) || isPartitionCatalogDir(p));
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isPartitionYaml(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        String name = path.getFileName().toString();
        return name.endsWith(".yaml") && !PARTITION_INDEX_FILE.equals(name);
    }

    static boolean isPartitionCatalogDir(Path path) {
        if (!Files.isDirectory(path)) {
            return false;
        }
        try (Stream<Path> stream = Files.list(path)) {
            return stream.anyMatch(RestResourcePaths::isCatalogFile);
        } catch (Exception e) {
            return false;
        }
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
