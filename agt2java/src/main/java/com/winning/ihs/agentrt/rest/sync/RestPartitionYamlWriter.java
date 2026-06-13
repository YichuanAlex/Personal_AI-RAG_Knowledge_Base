package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.RestConsulConfig;
import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
        sb.append("consulServices:\n");
        List<String> services = new ArrayList<>(draft.services());
        services.sort(String::compareTo);
        for (String svc : services) {
            sb.append("  - ").append(svc).append('\n');
        }
        RestSyncFileWriter.writeIfChanged(file, sb.toString());
    }

    static void writeIndex(Path file, RestConsulConfig consul, int totalServices,
                           Map<String, RestConsulPartitionDiscovery.PartitionDraft> partitions) throws IOException {
        RestSyncFileWriter.writeIfChanged(file, buildIndexYaml(consul, totalServices, partitions, null));
    }

    private static String buildIndexYaml(RestConsulConfig consul, int totalConsulServiceNames,
                                         Map<String, RestConsulPartitionDiscovery.PartitionDraft> draftPartitions,
                                         List<RetainedPartition> retainedPartitions) {
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.rest-partitions/v1\n");
        sb.append("consul:\n");
        sb.append("  datacenter: ").append(consul.getDatacenter()).append('\n');
        sb.append("  totalConsulServiceNames: ").append(totalConsulServiceNames).append('\n');
        if (draftPartitions != null) {
            sb.append("  totalDeployPartitions: ").append(draftPartitions.size()).append('\n');
            sb.append("partitions:\n");
            for (RestConsulPartitionDiscovery.PartitionDraft draft : draftPartitions.values()) {
                appendPartitionEntry(sb, draft.code(), draft.code(), draft.serials(), draft.services().size(),
                        false, "");
            }
        } else if (retainedPartitions != null) {
            sb.append("  totalDeployPartitions: ").append(retainedPartitions.size()).append('\n');
            sb.append("partitions:\n");
            for (RetainedPartition part : retainedPartitions) {
                appendPartitionEntry(sb, part.code(), part.regFrom(), part.instanceSerials(),
                        part.consulServiceCount(), part.enabled(), part.summary());
            }
        }
        return sb.toString();
    }

    private static void appendPartitionEntry(StringBuilder sb, String code, String regFrom,
                                             List<Integer> serials, int consulServiceCount,
                                             boolean enabled, String summary) {
        sb.append("  - code: ").append(code).append('\n');
        sb.append("    regFrom: ").append(regFrom).append('\n');
        sb.append("    instanceSerials: [").append(joinInts(serials)).append("]\n");
        sb.append("    consulServiceCount: ").append(consulServiceCount).append('\n');
        sb.append("    configFile: rest/").append(code).append("/partition.yaml\n");
        sb.append("    enabled: ").append(enabled).append('\n');
        sb.append("    summary: \"").append(escape(summary)).append("\"\n");
    }

    /** 同步完成后，仅保留磁盘上仍存在的分区条目 */
    static void writeRetainedIndex(Path file, RestConsulConfig consul, int totalConsulServiceNames,
                                   List<RetainedPartition> partitions) throws IOException {
        RestSyncFileWriter.writeIfChanged(file,
                buildIndexYaml(consul, totalConsulServiceNames, null, partitions));
    }

    record RetainedPartition(
            String code,
            String regFrom,
            List<Integer> instanceSerials,
            int consulServiceCount,
            boolean enabled,
            String summary
    ) {}

    /** 更新 gatewayPrefix / gatewayPrefixes；内容未变则不写文件 */
    static boolean updateGatewayPrefixes(Path file, String gatewayPrefix, List<String> gatewayPrefixes)
            throws IOException {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        String primary = gatewayPrefix == null ? "" : gatewayPrefix.trim();
        List<String> all = gatewayPrefixes == null ? List.of() : gatewayPrefixes.stream()
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (primary.isBlank() && !all.isEmpty()) {
            primary = all.get(0);
        }
        String text = Files.readString(file);
        String updated = replaceGatewayPrefixLine(text, primary);
        updated = replaceGatewayPrefixesBlock(updated, all);
        return RestSyncFileWriter.writeIfChanged(file, updated);
    }

    /** @deprecated 使用 {@link #updateGatewayPrefixes} */
    static boolean updateGatewayPrefix(Path file, String gatewayPrefix) throws IOException {
        String normalized = gatewayPrefix == null ? "" : gatewayPrefix.trim();
        return updateGatewayPrefixes(file, normalized, normalized.isBlank() ? List.of() : List.of(normalized));
    }

    private static String replaceGatewayPrefixLine(String text, String primary) {
        String line = "gatewayPrefix: \"" + escape(primary) + "\"\n";
        if (text.contains("gatewayPrefix:")) {
            return text.replaceAll("gatewayPrefix:.*\\n", line);
        }
        return text.replace("swaggerPath:", line + "swaggerPath:");
    }

    private static String replaceGatewayPrefixesBlock(String text, List<String> prefixes) {
        String blockPattern = "gatewayPrefixes:\\n(?:  - .+\\n)+";
        if (prefixes.isEmpty()) {
            return text.replaceAll(blockPattern, "");
        }
        StringBuilder block = new StringBuilder("gatewayPrefixes:\n");
        for (String prefix : prefixes) {
            block.append("  - ").append(prefix).append('\n');
        }
        if (text.contains("gatewayPrefixes:")) {
            return text.replaceAll(blockPattern, block.toString());
        }
        return text.replaceFirst(
                "(gatewayPrefix:.*\\n)",
                "$1" + block);
    }

    /** 移除历史同步写入的 endpoint 块（含 IP），运行时改由 Consul 解析 */
    static void stripEndpointBlock(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        String text = Files.readString(file);
        if (!text.contains("endpoint:")) {
            return;
        }
        String stripped = text.replaceAll("endpoint:\\n(?:  .+\\n)+", "");
        RestSyncFileWriter.writeIfChanged(file, stripped);
    }

    private static String joinInts(List<Integer> values) {
        List<Integer> sorted = new ArrayList<>(values);
        sorted.sort(Integer::compareTo);
        List<String> parts = new ArrayList<>();
        for (Integer v : sorted) {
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
