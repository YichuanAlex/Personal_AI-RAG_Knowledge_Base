package com.winning.ihs.agentrt.rest.loader;

import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** REST golden query → canonical tool_key 映射 */
public final class RestGoldenRegistry {

    private static volatile List<GoldenCase> cases = List.of();

    static {
        reload();
    }

    private RestGoldenRegistry() {}

    @SuppressWarnings("unchecked")
    public static void reload() {
        List<GoldenCase> loaded = new ArrayList<>();
        try (InputStream in = RestGoldenRegistry.class.getResourceAsStream("/finder/rest-golden.yaml")) {
            if (in == null) {
                cases = List.of();
                return;
            }
            Object raw = new Yaml().load(in);
            if (!(raw instanceof Map<?, ?> root)) {
                cases = List.of();
                return;
            }
            Object caseList = root.get("cases");
            if (!(caseList instanceof List<?> list)) {
                cases = List.of();
                return;
            }
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> m)) {
                    continue;
                }
                List<String> queries = stringList(m.get("queries"));
                String toolKey = str(m.get("tool_key"));
                String partition = str(m.get("partition"));
                if (queries.isEmpty() || toolKey.isBlank()) {
                    continue;
                }
                loaded.add(new GoldenCase(queries, toolKey, partition));
            }
        } catch (Exception e) {
            loaded = List.of();
        }
        cases = List.copyOf(loaded);
    }

    public static Optional<GoldenCase> match(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        String q = query.toLowerCase(Locale.ROOT);
        for (GoldenCase c : cases) {
            for (String pattern : c.queries()) {
                if (q.contains(pattern.toLowerCase(Locale.ROOT))) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    public record GoldenCase(List<String> queries, String toolKey, String partition) {}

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

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
