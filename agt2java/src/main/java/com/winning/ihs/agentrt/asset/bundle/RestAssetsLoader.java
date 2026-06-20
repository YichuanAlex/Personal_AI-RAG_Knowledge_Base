package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.rest.loader.RestCatalogLoader;
import com.winning.ihs.agentrt.rest.loader.RestPartitionLoader;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 加载 bundle {@code rest/} → {@link RestSlice}。 */
final class RestAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(RestAssetsLoader.class);

    private RestAssetsLoader() {}

    static List<RestSlice> load(Path bundleRoot) {
        Path restRoot = bundleRoot.resolve(BundleAssetType.REST.dirName());
        if (!Files.isDirectory(restRoot)) {
            return List.of();
        }
        LinkedHashMap<String, RestSlice> byCode = new LinkedHashMap<>();
        try (var stream = Files.list(restRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                Path partitionFile = dir.resolve("partition.yaml");
                if (!Files.isRegularFile(partitionFile)) {
                    continue;
                }
                RestPartition partition = RestPartitionLoader.loadFile(partitionFile);
                if (partition == null) {
                    continue;
                }
                List<RestOperation> operations = RestCatalogLoader.loadPartitionFromPath(dir, partition.code());
                byCode.put(partition.code(), new RestSlice(partition, List.copyOf(operations)));
            }
        } catch (Exception e) {
            log.warn("Failed to scan rest root {}: {}", restRoot, e.getMessage());
        }
        return List.copyOf(byCode.values());
    }
}
