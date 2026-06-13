package com.winning.ihs.agentrt.find.bench.export;

import com.winning.ihs.agentrt.core.bundle.BundleRef;
import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.tools.cli.CliSearchDocumentAdapter;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从真实 CLI catalog 导出 golden corpus 片段（YAML 格式）。
 * <p>
 * 用法：扫描 dgspace tools/ → 转为 SearchDocument → 输出可粘贴到 *.golden.yaml 的 corpus 块。
 */
public final class GoldenCorpusExporter {

    private GoldenCorpusExporter() {}

    public static List<SearchDocument> exportCliFromRoots(List<Path> toolYamlRoots) {
        List<BundleRef> refs = new ArrayList<>();
        for (Path root : toolYamlRoots) {
            if (root == null) {
                continue;
            }
            Path toolsDir = root.getFileName() != null && root.toString().endsWith("tool.yaml")
                    ? root.getParent().getParent()
                    : root;
            refs.add(new BundleRef(toolsDir, 50, "export"));
        }
        List<CliToolEntry> entries = CliToolScanner.scanRoots(refs);
        return entries.stream()
                .map(GoldenCorpusExporter::toGoldenDocument)
                .toList();
    }

    public static SearchDocument toGoldenDocument(CliToolEntry entry) {
        SearchDocument doc = CliSearchDocumentAdapter.toDocument(entry);
        Map<String, String> fields = new LinkedHashMap<>(doc.getFields());
        fields.put("package", entry.packageCode());
        fields.put("toolCode", entry.toolCode());
        fields.put("displayName", entry.displayName() != null ? entry.displayName() : "");
        if (entry.inputSchemaJson() != null && !entry.inputSchemaJson().isBlank()) {
            fields.putIfAbsent("schema", abbreviate(entry.inputSchemaJson(), 200));
        }
        String id = "cli:" + entry.packageCode() + "/" + entry.toolCode();
        return SearchDocument.of(id, doc.getText(), fields);
    }

    /** 将 corpus 转为 YAML 片段（不含顶层 scenario/cases） */
    public static String toCorpusYaml(List<SearchDocument> docs) {
        StringBuilder sb = new StringBuilder();
        sb.append("corpus:\n");
        for (SearchDocument doc : docs) {
            sb.append("  - id: ").append(yamlQuote(doc.getId())).append('\n');
            sb.append("    fields:\n");
            Map<String, String> fields = doc.getFields();
            writeField(sb, "toolCode", fields.get("toolCode"));
            writeField(sb, "package", fields.get("package"));
            writeField(sb, "description", fields.get("description"));
            if (fields.containsKey("displayName") && !fields.get("displayName").isBlank()) {
                writeField(sb, "displayName", fields.get("displayName"));
            }
            if (fields.containsKey("schema") && !fields.get("schema").isBlank()) {
                writeField(sb, "schema", fields.get("schema"));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static void writeField(StringBuilder sb, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        sb.append("      ").append(key).append(": ").append(yamlQuote(value)).append('\n');
    }

    private static String yamlQuote(String value) {
        if (value == null) {
            return "\"\"";
        }
        if (value.contains("\n") || value.contains(":") || value.contains("#")
                || value.startsWith(" ") || value.endsWith(" ")) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
        return value;
    }

    private static String abbreviate(String s, int max) {
        String oneLine = s.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max);
    }
}
