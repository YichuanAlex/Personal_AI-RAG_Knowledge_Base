package com.winning.ihs.agentrt.rest.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestConsulConfig;
import com.winning.ihs.agentrt.core.config.RestSyncConfig;
import com.winning.ihs.agentrt.rest.loader.RestPartitionLoader;
import com.winning.ihs.agentrt.rest.loader.RestResourcePaths;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** 从 Consul endpoint 拉 Swagger，写入 dgspace/system/rest */
public final class RestSwaggerCatalogSync {

    private static final Logger log = LoggerFactory.getLogger(RestSwaggerCatalogSync.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final AgentRTProp props;
    private final RestConsulClient consulClient;
    private final RestSyncConfig sync;
    private final RestConsulConfig consul;
    private final RestForwardEndpointResolver forwardResolver;

    public RestSwaggerCatalogSync(AgentRTProp props) throws Exception {
        this.props = props;
        this.consulClient = new RestConsulClient(props);
        this.sync = props.getRest().getSync();
        this.consul = props.getRest().getConsul();
        this.forwardResolver = RestForwardEndpointResolver.load(props);
    }

    public SyncSummary syncAll() throws Exception {
        Path partitionsDir = RestResourcePaths.restRoot(props);
        Files.createDirectories(partitionsDir);
        List<Map<String, Object>> results = new ArrayList<>();
        List<String> includes = sync.getIncludePartitions();
        try (Stream<Path> stream = Files.list(partitionsDir)) {
            List<Path> subDirs = stream.filter(Files::isDirectory).sorted().toList();
            for (Path sub : subDirs) {
                Path pf = sub.resolve("partition.yaml");
                if (!Files.isRegularFile(pf)) {
                    continue;
                }
                RestPartition part = RestPartitionLoader.loadFile(pf);
                if (part == null) {
                    continue;
                }
                if (!includes.isEmpty() && !includes.contains(part.code())) {
                    continue;
                }
                if (part.code() != null && part.code().startsWith("gateway-")) {
                    log.info("Rest swagger sync: skip manual gateway partition {}", part.code());
                    continue;
                }
                if ("unknown".equals(part.code())) {
                    log.info("Rest swagger sync: skip unknown partition");
                    deletePartitionDir(sub);
                    continue;
                }
                log.info("Rest swagger sync: {}", part.code());
                Path partDir = sub;
                Map<String, Object> result = syncPartition(part, pf);
                if (shouldRetainPartition(result)) {
                    results.add(result);
                } else {
                    deletePartitionDir(partDir);
                    log.info("Rest swagger sync: removed unreachable partition {} (status={})",
                            part.code(), result.get("status"));
                }
            }
        }
        Map<String, Object> index = new LinkedHashMap<>();
        index.put("apiVersion", "agentrt.rest-swagger-sync/v1");
        index.put("consulDatacenter", consul.getDatacenter());
        index.put("useForward", sync.isUseForward());
        index.put("outputDir", "dgspace/system/rest");
        index.put("partitions", results);
        Path indexFile = partitionsDir.resolve("sync-index.json");
        String indexJson = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(index);
        RestSyncFileWriter.writeIfChanged(indexFile, indexJson);
        refreshPartitionsIndex(partitionsDir);
        long ok = results.stream().filter(r -> "ok".equals(r.get("status"))).count();
        log.info("Rest swagger sync done: {}/{} partitions ok", ok, results.size());
        return new SyncSummary((int) ok, results.size(), indexFile);
    }

    private void refreshPartitionsIndex(Path partitionsDir) throws Exception {
        List<RestPartitionYamlWriter.RetainedPartition> retained = new ArrayList<>();
        try (Stream<Path> stream = Files.list(partitionsDir)) {
            for (Path sub : stream.filter(Files::isDirectory).sorted().toList()) {
                Path pf = sub.resolve("partition.yaml");
                if (!Files.isRegularFile(pf)) {
                    continue;
                }
                RestPartition part = RestPartitionLoader.loadFile(pf);
                if (part == null || RestPartitionReachability.shouldSkipCode(part.code())) {
                    continue;
                }
                retained.add(new RestPartitionYamlWriter.RetainedPartition(
                        part.code(),
                        part.regFrom() != null && !part.regFrom().isBlank() ? part.regFrom() : part.code(),
                        RestPartitionReachability.parseInstanceSerials(pf),
                        part.consulServices().size(),
                        part.enabled(),
                        part.summary() != null ? part.summary() : ""));
            }
        }
        int totalServices = readTotalConsulServiceNames(RestResourcePaths.partitionsIndex(props));
        RestPartitionYamlWriter.writeRetainedIndex(
                RestResourcePaths.partitionsIndex(props),
                consul,
                totalServices,
                retained);
        log.info("Rest swagger sync: partitions-index refreshed ({} retained)", retained.size());
    }

    private static int readTotalConsulServiceNames(Path indexFile) {
        if (!Files.isRegularFile(indexFile)) {
            return 0;
        }
        try {
            for (String line : Files.readAllLines(indexFile)) {
                String trimmed = line.strip();
                if (trimmed.startsWith("totalConsulServiceNames:")) {
                    return Integer.parseInt(trimmed.substring("totalConsulServiceNames:".length()).strip());
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return 0;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> syncPartition(RestPartition part, Path partitionFile) {
        Map<String, Object> result = new LinkedHashMap<>();
        String code = part.code();
        result.put("code", code);
        result.put("status", "ok");
        result.put("groups", 0);
        List<String> errors = new ArrayList<>();
        result.put("errors", errors);

        String lookup = !part.consulServices().isEmpty()
                ? part.consulServices().get(0) : code;
        try {
            List<RestConsulClient.ConsulServiceInstance> instances = consulClient.getServiceInstances(lookup);
            RestConsulClient.ConsulServiceInstance endpoint = pickEndpoint(instances);
            if (endpoint == null) {
                result.put("status", "no_endpoint");
                errors.add("no ServiceAddress/ServicePort");
                result.put("catalogCount", 0);
                return result;
            }
            RestPartitionYamlWriter.stripEndpointBlock(partitionFile);

            Path outDir = RestResourcePaths.restRoot(props).resolve(code);
            Files.createDirectories(outDir);

            String remoteBase = endpoint.address() + ":" + endpoint.port();
            String fetchBase = resolveFetchBase(endpoint.address(), endpoint.port(), errors);
            if (fetchBase == null) {
                result.put("status", "no_forward");
                result.put("catalogCount", 0);
                return result;
            }
            if (sync.isUseForward()) {
                log.info("Rest swagger sync forward {}: {} -> {}", code, remoteBase, fetchBase);
            }
            RestConsulClient.HttpJsonResponse resourcesResp =
                    consulClient.httpGetJson(fetchBase, sync.getSwaggerResourcesPath());
            List<Map<String, Object>> groups = resourcesResp.isOk() ? resourcesResp.asResourceList() : List.of();
            if (resourcesResp.isOk()) {
                String resourcesJson = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(groups);
                RestSyncFileWriter.writeIfChanged(outDir.resolve("swagger-resources.json"), resourcesJson);
                result.put("groups", groups.size());
            } else {
                errors.add("swagger-resources: " + resourcesResp.status() + " " + resourcesResp.error());
            }

            int catalogsWritten = 0;
            for (Map<String, Object> g : groups) {
                String gname = mapString(g, "name", "default");
                if (sync.getExcludeGroups().contains(gname)) {
                    log.debug("Sync partition {}: skip excluded group {}", code, gname);
                    continue;
                }
                String loc = mapString(g, "location", sync.getSwaggerPath());
                String path = swaggerDocPath(gname, loc);
                RestConsulClient.HttpJsonResponse docResp = consulClient.httpGetJson(fetchBase, path);
                if (!docResp.isOk()) {
                    errors.add("group " + gname + ": " + docResp.status() + " " + docResp.error());
                    continue;
                }
                Map<String, Object> doc = docResp.asObjectMap();
                Map<String, Object> summary = swaggerSummary(doc);
                summary.put("group", gname);
                summary.put("sourceUrl", path.startsWith("/") ? path : "/" + path);
                String contentHash = sha256(JSON.writeValueAsString(summary));
                Path catalogFile = outDir.resolve(gname + ".catalog.json");
                if (!RestSyncFileWriter.needsLegacyRewrite(catalogFile)
                        && RestSyncFileWriter.contentHashMatches(catalogFile, contentHash)) {
                    catalogsWritten++;
                    continue;
                }
                summary.put("contentHash", contentHash);
                RestSyncFileWriter.writeIfChanged(catalogFile,
                        JSON.writerWithDefaultPrettyPrinter().writeValueAsString(summary));
                catalogsWritten++;
            }
            result.put("catalogCount", catalogsWritten);
            if (catalogsWritten == 0) {
                result.put("status", "partial");
            } else if (!errors.isEmpty()) {
                result.put("status", "ok");
            }
            sanitizeLegacyCatalogs(outDir);
        } catch (Exception e) {
            result.put("status", "error");
            errors.add(e.getMessage());
            result.put("catalogCount", 0);
            log.warn("Rest swagger sync failed for {}: {}", code, e.getMessage());
        }
        return result;
    }

    private void sanitizeLegacyCatalogs(Path outDir) throws Exception {
        if (!Files.isDirectory(outDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(outDir)) {
            for (Path catalogFile : stream.filter(p -> p.getFileName().toString().endsWith(".catalog.json")).sorted().toList()) {
                if (!RestSyncFileWriter.needsLegacyRewrite(catalogFile)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> doc = JSON.readValue(catalogFile.toFile(), Map.class);
                doc.remove("host");
                Object sourceUrl = doc.get("sourceUrl");
                if (sourceUrl instanceof String s) {
                    int apiIdx = s.indexOf("/v2/");
                    if (apiIdx >= 0) {
                        doc.put("sourceUrl", s.substring(apiIdx));
                    }
                }
                doc.remove("contentHash");
                String contentHash = sha256(JSON.writeValueAsString(doc));
                doc.put("contentHash", contentHash);
                RestSyncFileWriter.writeIfChanged(catalogFile,
                        JSON.writerWithDefaultPrettyPrinter().writeValueAsString(doc));
                log.info("Rest swagger sync: sanitized legacy catalog {}", catalogFile.getFileName());
            }
        }
    }

    static boolean shouldRetainPartition(Map<String, Object> result) {
        if (result == null) {
            return false;
        }
        Object status = result.get("status");
        Object count = result.get("catalogCount");
        int catalogCount = count instanceof Number n ? n.intValue() : 0;
        return "ok".equals(status) && catalogCount > 0;
    }

    static void deletePartitionDir(Path partDir) {
        if (partDir == null || !Files.isDirectory(partDir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(partDir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to delete " + p + ": " + e.getMessage(), e);
                }
            });
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to delete partition dir " + partDir + ": " + e.getMessage(), e);
        }
    }

    private String resolveFetchBase(String address, int port, List<String> errors) {
        String direct = address + ":" + port;
        if (!sync.isUseForward()) {
            return direct;
        }
        return forwardResolver.resolveHttpBase(address, port).orElseGet(() -> {
            errors.add("no forward tunnel for " + direct);
            return null;
        });
    }

    private String swaggerDocPath(String groupName, String location) {
        if (location.contains("group=")) {
            return location.startsWith("/") ? location : "/" + location;
        }
        if (!"default".equals(groupName)) {
            return sync.getSwaggerPath() + "?group=" + groupName;
        }
        return sync.getSwaggerPath();
    }

    private static RestConsulClient.ConsulServiceInstance pickEndpoint(
            List<RestConsulClient.ConsulServiceInstance> instances) {
        if (instances == null || instances.isEmpty()) {
            return null;
        }
        for (RestConsulClient.ConsulServiceInstance inst : instances) {
            if (inst.hasEndpoint()) {
                return inst;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> swaggerSummary(Map<String, Object> doc) {
        Map<String, Object> paths = (Map<String, Object>) doc.getOrDefault("paths", Map.of());
        List<Map<String, Object>> tags = (List<Map<String, Object>>) doc.getOrDefault("tags", List.of());
        List<Map<String, Object>> ops = new ArrayList<>();
        for (Map.Entry<String, Object> pe : paths.entrySet()) {
            if (!(pe.getValue() instanceof Map<?, ?> methods)) {
                continue;
            }
            for (Map.Entry<?, ?> me : methods.entrySet()) {
                String method = String.valueOf(me.getKey());
                if (method.startsWith("x-") || !(me.getValue() instanceof Map<?, ?> spec)) {
                    continue;
                }
                Map<String, Object> op = new LinkedHashMap<>();
                op.put("path", pe.getKey());
                op.put("method", method.toUpperCase());
                op.put("operationId", spec.get("operationId"));
                op.put("summary", spec.get("summary"));
                Object desc = spec.get("description");
                op.put("description", desc == null ? "" : String.valueOf(desc).substring(0, Math.min(200, String.valueOf(desc).length())));
                op.put("tags", spec.get("tags"));
                List<Map<String, Object>> rawParams = (List<Map<String, Object>>) spec.get("parameters");
                List<Map<String, Object>> params = compactParams(rawParams);
                op.put("parameters", params);
                Map<String, Object> requestBody = extractRequestBody(rawParams, doc);
                if (!requestBody.isEmpty()) {
                    op.put("requestBody", requestBody);
                }
                ops.add(op);
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("catalogVersion", 2);
        summary.put("swagger", doc.get("swagger"));
        summary.put("info", doc.get("info"));
        summary.put("basePath", doc.get("basePath"));
        summary.put("pathCount", paths.size());
        summary.put("operationCount", ops.size());
        summary.put("tagCount", tags.size());
        summary.put("tags", tags.size() > 50 ? tags.subList(0, 50) : tags);
        summary.put("operations", ops);
        return summary;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractRequestBody(List<Map<String, Object>> params,
                                                          Map<String, Object> doc) {
        if (params == null) {
            return Map.of();
        }
        for (Map<String, Object> p : params) {
            if ("body".equals(p.get("in"))) {
                return RestSwaggerSchemaResolver.resolveBodyParam(p, doc);
            }
        }
        return Map.of();
    }

    private static List<Map<String, Object>> compactParams(List<Map<String, Object>> params) {
        if (params == null) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        int limit = Math.min(params.size(), 40);
        for (int i = 0; i < limit; i++) {
            out.add(compactParam(params.get(i)));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compactParam(Map<String, Object> p) {
        Map<String, Object> schema = p.get("schema") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", p.get("name"));
        out.put("in", p.get("in"));
        out.put("required", Boolean.TRUE.equals(p.get("required")));
        Object type = p.get("type");
        if (type == null) {
            type = schema.get("type");
        }
        if (type == null && "body".equals(p.get("in"))) {
            type = "object";
        }
        if (type == null) {
            type = "string";
        }
        out.put("type", type);
        Object desc = p.get("description");
        if (desc == null) {
            desc = schema.get("title");
        }
        out.put("description", desc == null ? "" : String.valueOf(desc).substring(0, Math.min(120, String.valueOf(desc).length())));
        return out;
    }

    private static String sha256(String raw) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest).substring(0, 16);
    }

    /** package-private for tests */
    static String dumpYaml(Map<String, Object> obj) throws Exception {
        return yamlDump(obj);
    }

    private static String yamlDump(Map<String, Object> obj) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> e : obj.entrySet()) {
            appendYaml(sb, e.getKey(), e.getValue(), 0);
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void appendYaml(StringBuilder sb, String key, Object val, int indent) {
        String pad = "  ".repeat(indent);
        if (val instanceof Map<?, ?> map) {
            sb.append(pad).append(key).append(":\n");
            for (Map.Entry<?, ?> e : map.entrySet()) {
                appendYaml(sb, String.valueOf(e.getKey()), e.getValue(), indent + 1);
            }
        } else if (val instanceof List<?> list) {
            sb.append(pad).append(key).append(":\n");
            for (Object item : list) {
                sb.append(pad).append("  - ").append(yamlScalar(item)).append('\n');
            }
        } else if (val instanceof Boolean b) {
            sb.append(pad).append(key).append(": ").append(b).append('\n');
        } else if (val instanceof Number) {
            sb.append(pad).append(key).append(": ").append(val).append('\n');
        } else {
            sb.append(pad).append(key).append(": ").append(yamlScalar(val)).append('\n');
        }
    }

    private static String mapString(Map<String, Object> map, String key, String defaultValue) {
        Object v = map.get(key);
        if (v == null) {
            return defaultValue;
        }
        return scalarString(v);
    }

    private static String yamlScalar(Object val) {
        if (val == null) {
            return "\"\"";
        }
        String s = scalarString(val);
        if (s.isEmpty()) {
            return "\"\"";
        }
        if (s.matches("-?\\d+") || "true".equals(s) || "false".equals(s)) {
            return s;
        }
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String scalarString(Object val) {
        if (val == null) {
            return "";
        }
        if (val instanceof JsonNode node) {
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return String.valueOf(val);
    }

    public record SyncSummary(int okCount, int totalCount, Path indexFile) {}
}
