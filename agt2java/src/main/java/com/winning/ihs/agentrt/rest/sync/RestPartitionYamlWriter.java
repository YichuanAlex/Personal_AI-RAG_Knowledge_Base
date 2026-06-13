package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.RestConsulConfig;
import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 写 rest/{code}/partition.yaml 与 partitions-index.yaml */
final class RestPartitionYamlWriter {

    private RestPartitionYamlWriter() {}

    static void writePartition(Path file, RestConsulPartitionDiscovery.PartitionDraft draft,
                               RestPartition existing) throws IOException {
        String gatewayPrefix = existing != null ? existing.gatewayPrefix() : "";
        String summary = existing != null ? existing.summary() : "";
        boolean enabled = existing != null && existing.enabled();
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.rest-partition/v1\n");
        sb.append("code: ").append(draft.code()).append('\n');
        sb.append("regFrom: ").append(draft.code()).append('\n');
        sb.append("instanceSerials: [").append(joinInts(draft.serials())).append("]\n");
        sb.append("gatewayPrefix: \"").append(escape(gatewayPrefix)).append("\"\n");
        sb.append("swaggerPath: /v2/api-docs\n");
        sb.append("summary: \"").append(escape(summary)).append("\"\n");
        sb.append("enabled: ").append(enabled).append('\n');
        if (existing != null && existing.hasEndpoint()) {
            sb.append("endpoint:\n");
            sb.append("  address: ").append(existing.endpoint().address()).append('\n');
            sb.append("  port: ").append(existing.endpoint().port()).append('\n');
            sb.append("  serviceId: ").append(existing.endpoint().serviceId()).append('\n');
            if (existing.endpoint().syncedAt() != null && !existing.endpoint().syncedAt().isBlank()) {
                sb.append("  syncedAt: ").append(existing.endpoint().syncedAt()).append('\n');
            }
        }
        sb.append("consulServices:\n");
        for (String svc : draft.services()) {
            sb.append("  - ").append(svc).append('\n');
        }
        Files.writeString(file, sb.toString());
    }

    static void writeIndex(Path file, RestConsulConfig consul, int totalServices,
                           Map<String, RestConsulPartitionDiscovery.PartitionDraft> partitions) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.rest-partitions/v1\n");
        sb.append("consul:\n");
        sb.append("  host: ").append(consul.getHost()).append('\n');
        sb.append("  port: ").append(consul.getPort()).append('\n');
        sb.append("  datacenter: ").append(consul.getDatacenter()).append('\n');
        sb.append("  discoveredAt: \"").append(LocalDate.now()).append("\"\n");
        sb.append("  totalConsulServiceNames: ").append(totalServices).append('\n');
        sb.append("  totalDeployPartitions: ").append(partitions.size()).append('\n');
        sb.append("partitions:\n");
        for (RestConsulPartitionDiscovery.PartitionDraft draft : partitions.values()) {
            sb.append("  - code: ").append(draft.code()).append('\n');
            sb.append("    regFrom: ").append(draft.code()).append('\n');
            sb.append("    instanceSerials: [").append(joinInts(draft.serials())).append("]\n");
            sb.append("    consulServiceCount: ").append(draft.services().size()).append('\n');
            sb.append("    configFile: rest/").append(draft.code()).append("/partition.yaml\n");
            sb.append("    enabled: false\n");
            sb.append("    summary: \"\"\n");
        }
        Files.writeString(file, sb.toString());
    }

    /** 同步完成后，仅保留磁盘上仍存在的分区条目 */
    static void writeRetainedIndex(Path file, RestConsulConfig consul, int totalConsulServiceNames,
                                   List<RetainedPartition> partitions) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.rest-partitions/v1\n");
        sb.append("consul:\n");
        sb.append("  host: ").append(consul.getHost()).append('\n');
        sb.append("  port: ").append(consul.getPort()).append('\n');
        sb.append("  datacenter: ").append(consul.getDatacenter()).append('\n');
        sb.append("  discoveredAt: \"").append(LocalDate.now()).append("\"\n");
        sb.append("  totalConsulServiceNames: ").append(totalConsulServiceNames).append('\n');
        sb.append("  totalDeployPartitions: ").append(partitions.size()).append('\n');
        sb.append("partitions:\n");
        for (RetainedPartition part : partitions) {
            sb.append("  - code: ").append(part.code()).append('\n');
            sb.append("    regFrom: ").append(part.regFrom()).append('\n');
            sb.append("    instanceSerials: [").append(joinInts(part.instanceSerials())).append("]\n");
            sb.append("    consulServiceCount: ").append(part.consulServiceCount()).append('\n');
            sb.append("    configFile: rest/").append(part.code()).append("/partition.yaml\n");
            sb.append("    enabled: ").append(part.enabled()).append('\n');
            sb.append("    summary: \"").append(escape(part.summary())).append("\"\n");
        }
        Files.writeString(file, sb.toString());
    }

    record RetainedPartition(
            String code,
            String regFrom,
            List<Integer> instanceSerials,
            int consulServiceCount,
            boolean enabled,
            String summary
    ) {}

    static void updateEndpoint(Path file, RestConsulClient.ConsulServiceInstance endpoint, String syncedAt)
            throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        String text = Files.readString(file);
        String block = "endpoint:\n"
                + "  address: " + endpoint.address() + "\n"
                + "  port: " + endpoint.port() + "\n"
                + "  serviceId: " + endpoint.serviceId() + "\n"
                + "  syncedAt: " + syncedAt + "\n";
        if (text.contains("endpoint:")) {
            text = text.replaceAll("endpoint:\\n(?:  .+\\n)+", block);
        } else {
            text = text.replace("consulServices:", block + "consulServices:");
        }
        Files.writeString(file, text);
    }

    private static String joinInts(List<Integer> values) {
        List<String> parts = new ArrayList<>();
        for (Integer v : values) {
            parts.add(String.valueOf(v));
        }
        return String.join(", ", parts);
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
