package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalCase;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Golden Dataset YAML 加载器（测试/压测用）。
 * <p>
 * 资源位于 {@code src/test/resources}，仅测试 classpath 可见。
 */
public class GoldenDatasetLoader {

    /** MCP 检索 golden 集 — {@code src/test/resources/finder/bench/mcp.golden.yaml} */
    public static final String MCP_GOLDEN_CLASSPATH = "finder/bench/mcp.golden.yaml";

    private final Yaml yaml = new Yaml();

    public EvalDataset loadFromClasspath(String resourcePath) {
        InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath);
        if (in == null) {
            throw new IllegalArgumentException("Resource not found: " + resourcePath);
        }
        try (in) {
            @SuppressWarnings("unchecked")
            Map<String, Object> root = yaml.load(in);
            return parse(root);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load dataset: " + resourcePath, e);
        }
    }

    public EvalDataset loadFromPath(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> root = yaml.load(in);
            return parse(root);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load dataset: " + path, e);
        }
    }

    @SuppressWarnings("unchecked")
    private EvalDataset parse(Map<String, Object> root) {
        String scenario = str(root.get("scenario"), "unknown");
        int topK = intVal(root.get("topK"), 10);
        List<SearchDocument> corpus = parseCorpus((List<Map<String, Object>>) root.get("corpus"));
        List<EvalCase> cases = parseCases((List<Map<String, Object>>) root.get("cases"));
        return new EvalDataset(scenario, topK, corpus, cases);
    }

    @SuppressWarnings("unchecked")
    private List<SearchDocument> parseCorpus(List<Map<String, Object>> items) {
        if (items == null) return List.of();
        List<SearchDocument> docs = new ArrayList<>();
        for (Map<String, Object> item : items) {
            String id = str(item.get("id"), "");
            Map<String, String> fields = toStringMap((Map<String, Object>) item.get("fields"));
            docs.add(SearchDocument.of(id, buildText(fields), fields));
        }
        return docs;
    }

    @SuppressWarnings("unchecked")
    private List<EvalCase> parseCases(List<Map<String, Object>> items) {
        if (items == null) return List.of();
        List<EvalCase> cases = new ArrayList<>();
        for (Map<String, Object> item : items) {
            cases.add(new EvalCase(
                    str(item.get("id"), ""),
                    str(item.get("query"), ""),
                    strList(item.get("relevant")),
                    strList(item.get("partial")),
                    strList(item.get("negative")),
                    strList(item.get("tags"))
            ));
        }
        return cases;
    }

    private static String buildText(Map<String, String> fields) {
        if (fields == null || fields.isEmpty()) return "";
        return String.join(" ", fields.values());
    }

    private static Map<String, String> toStringMap(Map<String, Object> map) {
        if (map == null) return Map.of();
        java.util.HashMap<String, String> out = new java.util.HashMap<>();
        map.forEach((k, v) -> out.put(k, v != null ? v.toString() : ""));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object obj) {
        if (obj == null) return List.of();
        if (obj instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object o : list) {
                if (o != null) out.add(o.toString());
            }
            return out;
        }
        return List.of(obj.toString());
    }

    private static String str(Object obj, String def) {
        return obj != null ? obj.toString() : def;
    }

    private static int intVal(Object obj, int def) {
        if (obj instanceof Number n) return n.intValue();
        if (obj != null) {
            try { return Integer.parseInt(obj.toString()); } catch (NumberFormatException ignored) {}
        }
        return def;
    }
}
