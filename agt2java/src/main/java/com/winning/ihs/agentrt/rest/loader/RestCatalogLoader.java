package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import com.winning.ihs.agentrt.rest.model.RestRequestBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 加载 rest/{code}/*.catalog.json */
public final class RestCatalogLoader {

    private static final Logger log = LoggerFactory.getLogger(RestCatalogLoader.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private RestCatalogLoader() {}

    /** 快速统计分区操作数 — 只读 catalog 头部 operationCount，不加载 operations 数组 */
    public static int countPartitionOperations(AgentRTProp props, String partitionCode) {
        Path groupsDir = RestResourcePaths.swagerPartitionDir(props, partitionCode);
        if (!Files.isDirectory(groupsDir)) {
            return 0;
        }
        int total = 0;
        try (var stream = Files.list(groupsDir)) {
            for (Path p : stream.filter(f -> f.getFileName().toString().endsWith(".catalog.json")).sorted().toList()) {
                total += readOperationCountHeader(p);
            }
        } catch (Exception e) {
            log.warn("Failed to count rest catalog for {}: {}", partitionCode, e.getMessage());
        }
        return total;
    }

    static int readOperationCountHeader(Path catalogFile) {
        try {
            JsonNode root = JSON.readTree(catalogFile.toFile());
            JsonNode count = root.get("operationCount");
            if (count != null && count.isNumber()) {
                return count.intValue();
            }
            JsonNode ops = root.get("operations");
            return ops != null && ops.isArray() ? ops.size() : 0;
        } catch (Exception e) {
            log.debug("Skip count for {}: {}", catalogFile, e.getMessage());
            return 0;
        }
    }

    public static List<RestOperation> loadPartitionCatalog(AgentRTProp props, String partitionCode) {
        Path groupsDir = RestResourcePaths.swagerPartitionDir(props, partitionCode);
        return loadPartitionFromPath(groupsDir, partitionCode);
    }

    /** 从指定分区目录加载全部 catalog.json（bench 导出用，不依赖 AgentRTProp） */
    public static List<RestOperation> loadPartitionFromPath(Path partitionDir, String partitionCode) {
        List<RestOperation> ops = new ArrayList<>();
        if (partitionDir == null || !Files.isDirectory(partitionDir)) {
            return ops;
        }
        try (var stream = Files.list(partitionDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".catalog.json"))
                    .sorted()
                    .forEach(p -> ops.addAll(loadCatalogFile(partitionCode, p)));
        } catch (Exception e) {
            log.warn("Failed to load rest catalog from {}: {}", partitionDir, e.getMessage());
        }
        return ops;
    }

    @SuppressWarnings("unchecked")
    static List<RestOperation> loadCatalogFile(String partitionCode, Path catalogFile) {
        List<RestOperation> ops = new ArrayList<>();
        try {
            Map<String, Object> doc = JSON.readValue(catalogFile.toFile(), new com.fasterxml.jackson.core.type.TypeReference<>() {});
            String group = catalogFile.getFileName().toString().replace(".catalog.json", "");
            String sourceUrl = str(doc.get("sourceUrl"));
            Object rawOps = doc.get("operations");
            if (!(rawOps instanceof List<?> list)) {
                return ops;
            }
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> m)) {
                    continue;
                }
                ops.add(new RestOperation(
                        partitionCode,
                        group,
                        str(m.get("path")),
                        str(m.get("method")),
                        str(m.get("operationId")),
                        str(m.get("summary")),
                        str(m.get("description")),
                        tagList(m.get("tags")),
                        sourceUrl,
                        paramList(m.get("parameters")),
                        requestBodyOf(m.get("requestBody")),
                        str(m.get("canonicalKey")).isBlank() ? null : str(m.get("canonicalKey"))));
            }
        } catch (Exception e) {
            log.warn("Skip catalog file {}: {}", catalogFile, e.getMessage());
        }
        return ops;
    }

    @SuppressWarnings("unchecked")
    private static List<RestParameter> paramList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<RestParameter> params = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            params.add(new RestParameter(
                    str(m.get("name")),
                    str(m.get("in")),
                    Boolean.TRUE.equals(m.get("required")),
                    str(m.get("type")),
                    str(m.get("description"))));
        }
        return List.copyOf(params);
    }

    @SuppressWarnings("unchecked")
    private static RestRequestBody requestBodyOf(Object raw) {
        if (!(raw instanceof Map<?, ?> m) || m.isEmpty()) {
            return null;
        }
        Map<String, Object> properties = m.get("properties") instanceof Map<?, ?> props
                ? (Map<String, Object>) props : Map.of();
        List<String> required = stringList(m.get("required"));
        List<String> tenancy = stringList(m.get("tenancyFields"));
        Map<String, Object> example = m.get("example") instanceof Map<?, ?> ex
                ? (Map<String, Object>) ex : Map.of();
        return new RestRequestBody(
                str(m.get("name")),
                str(m.get("schemaRef")).isBlank() ? null : str(m.get("schemaRef")),
                properties,
                required,
                tenancy,
                example);
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object o : list) {
            if (o != null) {
                out.add(String.valueOf(o));
            }
        }
        return List.copyOf(out);
    }

    @SuppressWarnings("unchecked")
    private static List<String> tagList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> tags = new ArrayList<>();
        for (Object o : list) {
            if (o != null) {
                tags.add(String.valueOf(o));
            }
        }
        return List.copyOf(tags);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
