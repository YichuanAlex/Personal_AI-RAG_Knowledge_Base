package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestAuthProvider;
import com.winning.ihs.agentrt.rest.loader.RestPartitionLoader;
import com.winning.ihs.agentrt.rest.loader.RestResourcePaths;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** 将 nginx 路由前缀写入 rest/{code}/partition.yaml 的 gatewayPrefix / gatewayPrefixes */
public final class RestGatewayPrefixSync {

    private static final Logger log = LoggerFactory.getLogger(RestGatewayPrefixSync.class);

    private RestGatewayPrefixSync() {}

    public static int apply(AgentRTProp props) throws Exception {
        if (!props.getRest().getSync().isSyncGatewayPrefix()) {
            log.info("Gateway prefix sync disabled");
            return 0;
        }
        RestAuthProvider authProvider = RestNginxGatewayPrefixLoader.newAuthProvider(props);
        if (authProvider == null) {
            log.info("Gateway prefix sync skipped: rest.auth disabled or login failed");
            return 0;
        }
        RestConsulClient consulClient = new RestConsulClient(props);
        HttpClient client = RestNginxGatewayPrefixLoader.newHttpClient(props.getRest().getSync());
        Path partitionsDir = RestResourcePaths.restRoot(props);
        if (!Files.isDirectory(partitionsDir)) {
            return 0;
        }
        int updated = 0;
        int resolved = 0;
        try (Stream<Path> stream = Files.list(partitionsDir)) {
            for (Path sub : stream.filter(Files::isDirectory).sorted().toList()) {
                Path partitionFile = sub.resolve("partition.yaml");
                if (!Files.isRegularFile(partitionFile)) {
                    continue;
                }
                RestPartition part = RestPartitionLoader.loadFile(partitionFile);
                if (part == null || RestPartitionReachability.shouldSkipCode(part.code())) {
                    continue;
                }
                Optional<Map<String, List<RestNginxLocationParser.LocationMapping>>> indexOpt =
                        RestNginxGatewayPrefixLoader.loadLocationIndexForPartition(
                                props, part, authProvider, client, consulClient);
                if (indexOpt.isEmpty()) {
                    continue;
                }
                List<String> prefixes = RestNginxLocationParser.resolvePrefixes(
                        part.code(), part.regFrom(), part.consulServices(), indexOpt.get());
                String primary = prefixes.isEmpty() ? "" : prefixes.get(0);
                if (!prefixes.isEmpty()) {
                    resolved++;
                }
                if (RestPartitionYamlWriter.updateGatewayPrefixes(partitionFile, primary, prefixes)) {
                    updated++;
                    log.info("Gateway prefix sync: {} -> {} ({} prefix(es))",
                            part.code(), primary.isBlank() ? "(empty)" : primary, prefixes.size());
                }
            }
        }
        log.info("Gateway prefix sync done: {} prefixes resolved, {} files updated", resolved, updated);
        return updated;
    }
}
