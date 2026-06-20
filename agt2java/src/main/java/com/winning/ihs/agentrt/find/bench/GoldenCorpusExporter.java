package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import com.winning.ihs.agentrt.core.skills.SkillGoldenBridge;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.rest.loader.RestCatalogLoader;
import com.winning.ihs.agentrt.rest.loader.RestGoldenBridge;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.tools.cli.CliSearchDocumentAdapter;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 从真实 CLI / REST / Skill catalog 导出 golden corpus 片段（YAML 格式）。
 */
public final class GoldenCorpusExporter {

    private GoldenCorpusExporter() {}

    // --- CLI ---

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
                .map(GoldenCorpusExporter::toCliGoldenDocument)
                .toList();
    }

    public static SearchDocument toCliGoldenDocument(CliToolEntry entry) {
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

    public static String toCliCorpusYaml(List<SearchDocument> docs) {
        return toCorpusYaml(docs, List.of("toolCode", "package", "description", "displayName", "schema"));
    }

    // --- REST ---

    public static List<SearchDocument> exportRestFromPartition(Path partitionDir, String partitionCode) {
        List<RestOperation> ops = RestCatalogLoader.loadPartitionFromPath(partitionDir, partitionCode);
        return ops.stream()
                .map(RestGoldenBridge::fromOperation)
                .map(RestGoldenBridge::toGoldenDocument)
                .toList();
    }

    public static String toRestCorpusYaml(List<SearchDocument> docs) {
        return toCorpusYaml(docs, List.of(
                "operationId", "description", "path", "method", "partitionCode", "swaggerGroup", "tag"));
    }

    // --- Skill ---

    public static List<SkillInfo> loadSkillsFromDir(Path skillsRoot, String bundleId) {
        if (skillsRoot == null || !Files.isDirectory(skillsRoot)) {
            return List.of();
        }
        SkillFileParser parser = new SkillFileParser();
        List<SkillInfo> skills = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(skillsRoot)) {
            stream.filter(p -> Files.isRegularFile(p)
                            && "SKILL.md".equals(p.getFileName().toString()))
                    .forEach(p -> {
                        try {
                            skills.add(parser.loadSkillFile(p, bundleId));
                        } catch (Exception ignored) {
                            // skip invalid skill files in export
                        }
                    });
        } catch (IOException ignored) {
            return List.of();
        }
        return skills;
    }

    public static List<SearchDocument> exportSkillsFromDir(Path skillsRoot, String bundleId) {
        return loadSkillsFromDir(skillsRoot, bundleId).stream()
                .map(SkillGoldenBridge::toGoldenDocument)
                .toList();
    }

    public static String toSkillCorpusYaml(List<SearchDocument> docs) {
        return toCorpusYaml(docs, List.of("name", "description", "category", "tags", "priority", "trigger"));
    }

    // --- 通用 ---

    public static String toCorpusYaml(List<SearchDocument> docs, List<String> fieldOrder) {
        StringBuilder sb = new StringBuilder();
        sb.append("corpus:\n");
        for (SearchDocument doc : docs) {
            sb.append("  - id: ").append(yamlQuote(doc.getId())).append('\n');
            sb.append("    fields:\n");
            Map<String, String> fields = doc.getFields();
            for (String key : fieldOrder) {
                writeField(sb, key, fields.get(key));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** @deprecated 使用 {@link #toCliCorpusYaml} */
    @Deprecated
    public static String toCorpusYaml(List<SearchDocument> docs) {
        return toCliCorpusYaml(docs);
    }

    /** @deprecated 使用 {@link #toCliGoldenDocument} */
    @Deprecated
    public static SearchDocument toGoldenDocument(CliToolEntry entry) {
        return toCliGoldenDocument(entry);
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
