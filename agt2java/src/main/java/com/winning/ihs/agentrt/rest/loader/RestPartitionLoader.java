package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 加载 rest/{code}/partition.yaml */
public final class RestPartitionLoader {

    private static final Logger log = LoggerFactory.getLogger(RestPartitionLoader.class);

    private RestPartitionLoader() {}

    public static Map<String, RestPartition> loadAll(AgentRTProp props) {
        Path dir = RestResourcePaths.restRoot(props);
        Map<String, RestPartition> out = new LinkedHashMap<>();
        if (!Files.isDirectory(dir)) {
            log.info("Rest consul partitions dir not found: {}", dir);
            return out;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isDirectory)
                    .sorted()
                    .forEach(sub -> {
                        Path pf = sub.resolve("partition.yaml");
                        if (!Files.isRegularFile(pf)) {
                            return;
                        }
                        RestPartition part = loadFile(pf);
                        if (part != null) {
                            out.put(part.code(), part);
                        }
                    });
        } catch (Exception e) {
            log.warn("Failed to list rest partitions: {}", e.getMessage());
        }
        log.info("Loaded {} rest partitions from {}", out.size(), dir);
        return out;
    }

    public static RestPartition loadFile(Path path) {
        try {
            Map<String, Object> data = parseSimpleYaml(path);
            String code = str(data.get("code"));
            if (code == null || code.isBlank()) {
                code = path.getFileName().toString().replace(".yaml", "");
            }
            RestEndpoint endpoint = parseEndpoint(data.get("endpoint"));
            @SuppressWarnings("unchecked")
            List<String> services = (List<String>) data.getOrDefault("consulServices", List.of());
            @SuppressWarnings("unchecked")
            List<String> gatewayPrefixes = (List<String>) data.getOrDefault("gatewayPrefixes", List.of());
            String gatewayPrefix = str(data.get("gatewayPrefix"));
            if (gatewayPrefixes.isEmpty() && !gatewayPrefix.isBlank()) {
                gatewayPrefixes = List.of(gatewayPrefix);
            }
            return new RestPartition(
                    code,
                    str(data.get("regFrom")),
                    str(data.get("summary")),
                    gatewayPrefix,
                    List.copyOf(gatewayPrefixes),
                    str(data.get("swaggerPath")),
                    bool(data.get("enabled")),
                    endpoint,
                    List.copyOf(services));
        } catch (Exception e) {
            log.warn("Skip rest partition {}: {}", path, e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static RestEndpoint parseEndpoint(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        String address = str(map.get("address"));
        int port = intVal(map.get("port"));
        return new RestEndpoint(address, port, str(map.get("serviceId")), str(map.get("syncedAt")));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseSimpleYaml(Path path) throws Exception {
        Map<String, Object> root = new LinkedHashMap<>();
        String section = null;
        Map<String, Object> endpoint = null;
        List<String> consulServices = null;
        List<String> gatewayPrefixes = null;
        for (String line : Files.readAllLines(path)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.equals("endpoint:")) {
                section = "endpoint";
                endpoint = new LinkedHashMap<>();
                continue;
            }
            if (trimmed.equals("consulServices:")) {
                section = "consulServices";
                consulServices = new ArrayList<>();
                continue;
            }
            if (trimmed.equals("gatewayPrefixes:")) {
                section = "gatewayPrefixes";
                gatewayPrefixes = new ArrayList<>();
                continue;
            }
            if (trimmed.startsWith("- ") && "consulServices".equals(section)) {
                consulServices.add(trimmed.substring(2).strip());
                continue;
            }
            if (trimmed.startsWith("- ") && "gatewayPrefixes".equals(section)) {
                gatewayPrefixes.add(unquote(trimmed.substring(2).strip()));
                continue;
            }
            if ("endpoint".equals(section) && trimmed.contains(":")) {
                int idx = trimmed.indexOf(':');
                String key = trimmed.substring(0, idx).strip();
                String val = unquote(trimmed.substring(idx + 1).strip());
                endpoint.put(key, "port".equals(key) ? intVal(val) : val);
                continue;
            }
            if (trimmed.contains(":") && !trimmed.startsWith("-")) {
                section = null;
                int idx = trimmed.indexOf(':');
                String key = trimmed.substring(0, idx).strip();
                String val = trimmed.substring(idx + 1).strip();
                if (val.contains("#")) {
                    val = val.substring(0, val.indexOf('#')).strip();
                }
                val = unquote(val);
                if ("enabled".equals(key)) {
                    root.put(key, "true".equalsIgnoreCase(val));
                } else {
                    root.put(key, val);
                }
                continue;
            }
        }
        if (endpoint != null) {
            root.put("endpoint", endpoint);
        }
        if (consulServices != null) {
            root.put("consulServices", consulServices);
        }
        if (gatewayPrefixes != null) {
            root.put("gatewayPrefixes", gatewayPrefixes);
        }
        return root;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static boolean bool(Object o) {
        if (o instanceof Boolean b) {
            return b;
        }
        return "true".equalsIgnoreCase(str(o));
    }

    private static int intVal(Object o) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String unquote(String s) {
        if (s == null) {
            return "";
        }
        if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }
}
