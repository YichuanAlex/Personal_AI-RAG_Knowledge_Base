package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestConsulConfig;
import com.winning.ihs.agentrt.rest.loader.RestPartitionLoader;
import com.winning.ihs.agentrt.rest.loader.RestResourcePaths;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 从 Consul Catalog 发现 regFrom 分区，写入 rest/{code}/partition.yaml */
public final class RestConsulPartitionDiscovery {

    private static final Logger log = LoggerFactory.getLogger(RestConsulPartitionDiscovery.class);

    private RestConsulPartitionDiscovery() {}

    public static int discover(AgentRTProp props) throws Exception {
        RestConsulConfig consul = props.getRest().getConsul();
        RestConsulClient client = new RestConsulClient(props);
        List<String> serviceNames = client.listServiceNames();
        log.info("Consul discovery: {} service names from {}", serviceNames.size(), consul.baseUrl());

        Map<String, PartitionDraft> drafts = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(16, Math.max(4, serviceNames.size())));
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (String name : serviceNames) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                futures.add(pool.submit(() -> {
                    try {
                        for (RestConsulClient.ConsulServiceInstance inst : client.getServiceInstances(name)) {
                            String regFrom = inst.regFrom();
                            drafts.computeIfAbsent(regFrom, PartitionDraft::new).addService(name, inst);
                        }
                    } catch (Exception e) {
                        log.debug("Skip consul service {}: {}", name, e.getMessage());
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        Path partitionsDir = RestResourcePaths.restRoot(props);
        Files.createDirectories(partitionsDir);
        Map<String, PartitionDraft> sorted = new TreeMap<>(drafts);
        Map<String, PartitionDraft> materialized = new LinkedHashMap<>();
        int skipped = 0;
        for (PartitionDraft draft : sorted.values()) {
            if (RestPartitionReachability.shouldSkipCode(draft.code())) {
                skipped++;
                continue;
            }
            Path partitionFile = partitionsDir.resolve(draft.code()).resolve("partition.yaml");
            boolean exists = Files.isRegularFile(partitionFile);
            if (!exists && !RestPartitionReachability.isSwaggerReachable(props, client, draft)) {
                skipped++;
                log.debug("Consul discovery: skip unreachable partition {}", draft.code());
                continue;
            }
            RestPartition existing = loadExisting(props, draft.code());
            Path subDir = partitionsDir.resolve(draft.code());
            Files.createDirectories(subDir);
            RestPartitionYamlWriter.writePartition(partitionFile, draft, existing);
            materialized.put(draft.code(), draft);
        }
        RestPartitionYamlWriter.writeIndex(
                RestResourcePaths.partitionsIndex(props),
                consul,
                serviceNames.size(),
                materialized);
        log.info("Consul discovery wrote {} partitions under {} (skipped {})",
                materialized.size(), partitionsDir, skipped);
        return materialized.size();
    }

    private static RestPartition loadExisting(AgentRTProp props, String code) {
        Path file = RestResourcePaths.consulPartitionFile(props, code);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        return RestPartitionLoader.loadFile(file);
    }

    public static final class PartitionDraft {
        private final String code;
        private final Set<String> services = new LinkedHashSet<>();
        private final Set<Integer> serials = new LinkedHashSet<>();

        PartitionDraft(String code) {
            this.code = code;
        }

        synchronized void addService(String serviceName, RestConsulClient.ConsulServiceInstance inst) {
            if (serviceName == null || serviceName.isBlank()) {
                return;
            }
            services.add(serviceName);
            Integer serial = RestConsulClient.parseSerial(inst.tags());
            if (serial != null) {
                serials.add(serial);
            }
        }

        public String code() {
            return code;
        }

        public synchronized List<String> services() {
            return List.copyOf(services);
        }

        public synchronized List<Integer> serials() {
            return List.copyOf(serials);
        }
    }
}
