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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 从 Consul endpoint 拉 Swagger，写入 dgspace/system/rest/swager */
public final class RestSwaggerCatalogSync {

    private static final Logger log = LoggerFactory.getLogger(RestSwaggerCatalogSync.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_SAVE_BYTES = 8 * 1024 * 1024;
    private static final Pattern GROUP_TAIL = Pattern.compile("^winning-(amts|bas|bmts|mas|mds|ias)-");

    private final AgentRTProp props;
    private final RestConsulClient consulClient;
    private final RestSyncConfig sync;
    private final RestConsulConfig consul;

    public RestSwaggerCatalogSync(AgentRTProp props) {
        this.props = props;
        this.consulClient = new RestConsulClient(props);
        this.sync = props.getRest().getSync();
        this.consul = props.getRest().getConsul();
    }

    public SyncSummary syncAll() throws Exception {
        Path partitionsDir = RestResourcePaths.consulRoot(props).resolve(RestResourcePaths.PARTITIONS_DIR);
        Path swagerDir = RestResourcePaths.swagerRoot(props);
        Files.createDirectories(swagerDir);
        List<Map<String, Object>> results = new ArrayList<>();
        List<String> includes = sync.getIncludePartitions();
        try (Stream<Path> stream = Files.list(partitionsDir)) {
            List<Path> files = stream.filter(p -> p.toString().endsWith(".yaml")).sorted().toList();
            for (Path pf : files) {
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
                log.info("Rest swagger sync: {}", part.code());
                results.add(syncPartition(part, pf));
            }
        }
        Map<String, Object> index = new LinkedHashMap<>();
        index.put("apiVersion", "agentrt.rest-swagger-sync/v1");
        index.put("syncedAt", Instant.now().toString());
        index.put("consul", consul.getHost() + ":" + consul.getPort());
        index.put("outputDir", "dgspace/system/rest/swager/partitions");
        index.put("partitions", results);
        Path indexFile = swagerDir.resolve("sync-index.json");
        Files.writeString(indexFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(index));
        long ok = results.stream().filter(r -> "ok".equals(r.get("status"))).count();
        log.info("Rest swagger sync done: {}/{} partitions ok", ok, results.size());
        return new SyncSummary((int) ok, results.size(), indexFile);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> syncPartition(RestPartition part, Path partitionFile) {
        Map<String, Object> result = new LinkedHashMap<>();
        String code = part.code();
        result.put("code", code);
        result.put("status", "ok");
        result.put("services", 0);
        result.put("groups", 0);
        List<String> errors = new ArrayList<>();
        result.put("errors", errors);

        String lookup = "unknown".equals(code) && !part.consulServices().isEmpty()
                ? part.consulServices().get(0) : code;
        try {
            List<RestConsulClient.ConsulServiceInstance> instances = consulClient.getServiceInstances(lookup);
            RestConsulClient.ConsulServiceInstance endpoint = pickEndpoint(instances);
            if (endpoint == null) {
                result.put("status", "no_endpoint");
                errors.add("no ServiceAddress/ServicePort");
                return result;
            }
            String syncedAt = Instant.now().toString();
            RestPartitionYamlWriter.updateEndpoint(partitionFile, endpoint, syncedAt);

            Path outDir = RestResourcePaths.swagerRoot(props).resolve("partitions").resolve(code);
            Files.createDirectories(outDir);
            writePartitionMeta(outDir, part, endpoint, syncedAt);

            String base = endpoint.address() + ":" + endpoint.port();
            RestConsulClient.HttpJsonResponse resourcesResp =
                    consulClient.httpGetJson(base, sync.getSwaggerResourcesPath());
            List<Map<String, Object>> groups = resourcesResp.isOk() ? resourcesResp.asResourceList() : List.of();
            if (resourcesResp.isOk()) {
                Files.writeString(outDir.resolve("swagger-resources.json"),
                        JSON.writerWithDefaultPrettyPrinter().writeValueAsString(groups));
                result.put("groups", groups.size());
            } else {
                errors.add("swagger-resources: " + resourcesResp.status() + " " + resourcesResp.error());
            }

            Path groupsDir = outDir.resolve("groups");
            Path servicesDir = outDir.resolve("services");
            Files.createDirectories(groupsDir);
            Files.createDirectories(servicesDir);
            Map<String, Map<String, Object>> fetched = new LinkedHashMap<>();

            for (Map<String, Object> g : groups) {
                String gname = mapString(g, "name", "default");
                String loc = mapString(g, "location", sync.getSwaggerPath());
                String path = swaggerDocPath(gname, loc);
                RestConsulClient.HttpJsonResponse docResp = consulClient.httpGetJson(base, path);
                if (!docResp.isOk()) {
                    errors.add("group " + gname + ": " + docResp.status() + " " + docResp.error());
                    continue;
                }
                Map<String, Object> doc = docResp.asObjectMap();
                fetched.put(gname, doc);
                String compact = JSON.writeValueAsString(doc);
                if (compact.getBytes(StandardCharsets.UTF_8).length <= MAX_SAVE_BYTES) {
                    Files.writeString(groupsDir.resolve(gname + ".swagger.json"),
                            JSON.writerWithDefaultPrettyPrinter().writeValueAsString(doc));
                }
                Map<String, Object> summary = swaggerSummary(doc);
                summary.put("group", gname);
                summary.put("sourceUrl", "http://" + base + path);
                summary.put("contentHash", sha256(compact));
                Files.writeString(groupsDir.resolve(gname + ".catalog.json"),
                        JSON.writerWithDefaultPrettyPrinter().writeValueAsString(summary));
            }

            for (String svc : part.consulServices()) {
                result.put("services", ((Number) result.get("services")).intValue() + 1);
                String mapped = matchGroup(svc, groups);
                Map<String, Object> svcMeta = new LinkedHashMap<>();
                svcMeta.put("consulServiceName", svc);
                svcMeta.put("mappedSwaggerGroup", mapped);
                svcMeta.put("endpoint", endpointMeta(endpoint));
                if (mapped != null && fetched.containsKey(mapped)) {
                    Map<String, Object> s = swaggerSummary(fetched.get(mapped));
                    svcMeta.put("pathCount", s.get("pathCount"));
                    svcMeta.put("operationCount", s.get("operationCount"));
                    svcMeta.put("info", s.get("info"));
                } else {
                    svcMeta.put("note", "no dedicated swagger group; see partition groups/");
                }
                Files.writeString(servicesDir.resolve(svc + ".meta.yaml"), yamlDump(svcMeta));
            }
            if (!errors.isEmpty() && groups.isEmpty()) {
                result.put("status", "partial");
            }
        } catch (Exception e) {
            result.put("status", "error");
            errors.add(e.getMessage());
            log.warn("Rest swagger sync failed for {}: {}", code, e.getMessage());
        }
        return result;
    }

    private void writePartitionMeta(Path outDir, RestPartition part,
                                    RestConsulClient.ConsulServiceInstance endpoint, String syncedAt)
            throws Exception {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("code", part.code());
        meta.put("regFrom", part.regFrom());
        meta.put("endpoint", endpointMeta(endpoint));
        meta.put("swaggerPath", sync.getSwaggerPath());
        meta.put("syncedAt", syncedAt);
        meta.put("consulHost", consul.getHost());
        Files.writeString(outDir.resolve("meta.yaml"), yamlDump(meta));
    }

    private static Map<String, Object> endpointMeta(RestConsulClient.ConsulServiceInstance endpoint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("address", endpoint.address());
        m.put("port", endpoint.port());
        m.put("serviceId", endpoint.serviceId());
        return m;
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
                op.put("parameters", compactParams((List<Map<String, Object>>) spec.get("parameters")));
                ops.add(op);
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("swagger", doc.get("swagger"));
        summary.put("info", doc.get("info"));
        summary.put("host", doc.get("host"));
        summary.put("basePath", doc.get("basePath"));
        summary.put("pathCount", paths.size());
        summary.put("operationCount", ops.size());
        summary.put("tagCount", tags.size());
        summary.put("tags", tags.size() > 50 ? tags.subList(0, 50) : tags);
        summary.put("operations", ops);
        return summary;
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

    static String matchGroup(String serviceName, List<Map<String, Object>> groups) {
        List<String> names = groups.stream()
                .map(g -> String.valueOf(g.getOrDefault("name", "")))
                .toList();
        if (names.contains(serviceName)) {
            return serviceName;
        }
        for (String n : names) {
            if (n.contains(serviceName) || serviceName.contains(n)) {
                return n;
            }
        }
        Matcher m = GROUP_TAIL.matcher(serviceName);
        String tail = m.find() ? serviceName.substring(m.end()) : serviceName;
        for (String n : names) {
            if (!tail.isBlank() && (n.contains(tail) || n.endsWith(tail))) {
                return n;
            }
        }
        if (names.contains("default")) {
            return "default";
        }
        return names.size() == 1 ? names.get(0) : null;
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
