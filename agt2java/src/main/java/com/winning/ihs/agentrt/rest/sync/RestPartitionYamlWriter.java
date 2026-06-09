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

/** 写 consul/partitions/*.yaml 与 partitions-index.yaml */
final class RestPartitionYamlWriter {

    private RestPartitionYamlWriter() {}

    static void writePartition(Path file, RestConsulPartitionDiscovery.PartitionDraft draft,
                               RestPartition existing) throws IOException {
        String gatewayPrefix = existing != null ? existing.gatewayPrefix() : "";
        String summary = existing != null ? existing.summary() : "";
        boolean enabled = existing != null && existing.enabled();
        String consulLookup = existing != null ? existing.consulLookup() : "";
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.rest-partition/v1\n");
        sb.append("code: ").append(draft.code()).append('\n');
        sb.append("regFrom: ").append(draft.code()).append('\n');
        sb.append("gatewayPrefix: \"").append(escape(gatewayPrefix)).append("\"\n");
        sb.append("swaggerPath: /v2/api-docs\n");
        sb.append("summary: \"").append(escape(summary)).append("\"\n");
        sb.append("enabled: ").append(enabled).append('\n');
        if (consulLookup != null && !consulLookup.isBlank() && !consulLookup.equals(draft.code())) {
            sb.append("consulLookup: ").append(consulLookup).append('\n');
        }
        if (isManualGatewayPartition(existing)) {
            sb.append("endpoint:\n");
            sb.append("  address: ").append(existing.endpoint().address()).append('\n');
            sb.append("  port: ").append(existing.endpoint().port()).append('\n');
            sb.append("  serviceId: ").append(existing.endpoint().serviceId()).append('\n');
        }
        sb.append("consulServices:\n");
        List<String> sortedServices = new ArrayList<>(draft.services());
        java.util.Collections.sort(sortedServices);
        for (String svc : sortedServices) {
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
            sb.append("    consulServiceCount: ").append(draft.services().size()).append('\n');
            sb.append("    configFile: partitions/").append(draft.code()).append(".yaml\n");
            sb.append("    enabled: false\n");
            sb.append("    summary: \"\"\n");
        }
        Files.writeString(file, sb.toString());
    }

    private static boolean isManualGatewayPartition(RestPartition existing) {
        return existing != null
                && existing.hasStaticEndpoint()
                && existing.code() != null
                && existing.code().startsWith("gateway-");
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
