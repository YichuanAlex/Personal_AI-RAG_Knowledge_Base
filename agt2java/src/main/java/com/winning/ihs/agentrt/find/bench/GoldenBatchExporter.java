package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.core.bundle.BundleRef;
import com.winning.ihs.agentrt.core.skills.SkillFindSearch;
import com.winning.ihs.agentrt.core.skills.SkillGoldenBridge;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
import com.winning.ihs.agentrt.find.bench.EvalCase;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.MetricsCalculator;
import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.tools.cli.CliFindSearch;
import com.winning.ihs.agentrt.tools.cli.CliGoldenBridge;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;
import com.winning.ihs.agentrt.rest.loader.RestCatalogLoader;
import com.winning.ihs.agentrt.rest.loader.RestFindSearch;
import com.winning.ihs.agentrt.rest.loader.RestGoldenBridge;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 从 dgspace REST / Skill catalog 批量采样 corpus + 半自动生成 golden cases。
 */
public final class GoldenBatchExporter {

    public record SkillRoot(String bundleId, Path skillsDir) {}

    public static List<String> listPartitionCodes(Path restRoot) throws IOException {
        if (restRoot == null || !Files.isDirectory(restRoot)) {
            return List.of();
        }
        List<String> codes = new ArrayList<>();
        try (Stream<Path> stream = Files.list(restRoot)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.startsWith("winning-") || name.startsWith("partition-"))
                    .sorted()
                    .forEach(codes::add);
        }
        return codes;
    }

    /**
     * 批量采样并自动生成已验证 cases。
     *
     * @param restRoot            dgspace/system/rest
     * @param maxPartitions       最多扫描分区数
     * @param maxOpsPerPartition  每分区最多尝试操作数
     * @param maxTotalCases       总 case 上限
     */
    public static EvalDataset buildSampledRestDataset(
            Path restRoot,
            int maxPartitions,
            int maxOpsPerPartition,
            int maxTotalCases) throws IOException {

        List<String> partitions = listPartitionCodes(restRoot);
        if (partitions.isEmpty()) {
            return new EvalDataset("rest-catalog", 10, List.of(), List.of());
        }

        List<RestOperation> sampledOps = new ArrayList<>();
        int partitionLimit = Math.min(maxPartitions, partitions.size());
        for (int i = 0; i < partitionLimit; i++) {
            String code = partitions.get(i);
            Path dir = restRoot.resolve(code);
            List<RestOperation> ops = RestCatalogLoader.loadPartitionFromPath(dir, code);
            ops.stream()
                    .filter(GoldenBatchExporter::isCandidateOp)
                    .sorted(Comparator.comparing(RestOperation::operationId))
                    .limit(maxOpsPerPartition)
                    .forEach(sampledOps::add);
        }

        List<RestToolInfo> tools = sampledOps.stream()
                .map(RestGoldenBridge::fromOperation)
                .toList();
        List<SearchDocument> corpus = tools.stream()
                .map(RestGoldenBridge::toGoldenDocument)
                .toList();

        RestFindSearch search = RestFindSearch.build(tools);
        GoldenCaseGenerator.RestCaseValidator validator = (query, expected) -> {
            var ranked = search.search(query, 10);
            return MetricsCalculator.hitAt1(ranked, List.of(expected)) >= 1.0;
        };

        List<EvalCase> cases = new ArrayList<>();
        int caseSeq = 1;
        for (RestOperation op : sampledOps) {
            if (cases.size() >= maxTotalCases) {
                break;
            }
            RestToolInfo tool = RestGoldenBridge.fromOperation(op);
            List<String> tags = buildTags(op);
            var generated = GoldenCaseGenerator.tryGenerateRestCase(
                    tool, op, validator, "auto-rest-" + String.format("%03d", caseSeq), tags);
            if (generated.isPresent()) {
                cases.add(generated.get());
                caseSeq++;
            }
        }

        return new EvalDataset("rest-catalog", 10, corpus, cases);
    }

    public static List<SkillRoot> defaultSkillRoots(Path dgspaceRoot) {
        if (dgspaceRoot == null) {
            return List.of();
        }
        return List.of(
                new SkillRoot("mdtms", dgspaceRoot.resolve("agents/mdtms/.agent/skills")),
                new SkillRoot("emrqc", dgspaceRoot.resolve("agents/emrqc/.agent/skills")),
                new SkillRoot("emrwrt", dgspaceRoot.resolve("doppel/admin/emrwrt/.agent/skills"))
        );
    }

    /**
     * 从 dgspace Skill 目录批量采样并自动生成已验证 cases。
     */
    public static EvalDataset buildSampledSkillDataset(
            Path dgspaceRoot,
            int maxSkillsPerRoot,
            int maxTotalCases) {

        List<SkillInfo> sampled = new ArrayList<>();
        for (SkillRoot root : defaultSkillRoots(dgspaceRoot)) {
            if (!Files.isDirectory(root.skillsDir())) {
                continue;
            }
            GoldenCorpusExporter.loadSkillsFromDir(root.skillsDir(), root.bundleId()).stream()
                    .limit(maxSkillsPerRoot)
                    .forEach(sampled::add);
        }

        if (sampled.isEmpty()) {
            return new EvalDataset("skill-catalog", 10, List.of(), List.of());
        }

        List<SkillInfo> benchSkills = new ArrayList<>();
        List<SearchDocument> corpus = new ArrayList<>();
        for (SkillInfo skill : sampled) {
            SearchDocument doc = SkillGoldenBridge.toGoldenDocument(skill);
            corpus.add(doc);
            benchSkills.add(toBenchSkill(skill, doc.getId()));
        }

        SkillFindSearch search = SkillFindSearch.build(benchSkills, null, null);
        GoldenCaseGenerator.SkillCaseValidator validator = (query, expectedGoldenId) -> {
            var result = search.search(query, 10);
            if (result.getSkills().isEmpty()) {
                return false;
            }
            String topId = result.getSkills().get(0).getName();
            return expectedGoldenId.equals(topId);
        };

        List<EvalCase> cases = new ArrayList<>();
        int caseSeq = 1;
        for (int i = 0; i < sampled.size(); i++) {
            if (cases.size() >= maxTotalCases) {
                break;
            }
            SkillInfo skill = sampled.get(i);
            SearchDocument doc = corpus.get(i);
            var generated = GoldenCaseGenerator.tryGenerateSkillCase(
                    doc.getId(), skill, validator,
                    "auto-skill-" + String.format("%03d", caseSeq),
                    buildSkillTags(skill));
            if (generated.isPresent()) {
                cases.add(generated.get());
                caseSeq++;
            }
        }

        return new EvalDataset("skill-catalog", 10, corpus, cases);
    }

    /**
     * 从 dgspace/system/tools 批量采样 CLI 工具并自动生成已验证 cases。
     */
    public static EvalDataset buildSampledCliDataset(
            Path toolsRoot,
            int maxPackages,
            int maxToolsPerPackage,
            int maxTotalCases) throws IOException {

        if (toolsRoot == null || !Files.isDirectory(toolsRoot)) {
            return new EvalDataset("cli-catalog", 10, List.of(), List.of());
        }

        List<String> packages = listCliPackages(toolsRoot);
        var refs = List.of(new BundleRef(toolsRoot.getParent(), 50, "system"));
        List<CliToolEntry> all = CliToolScanner.scanRoots(refs);

        List<CliToolEntry> sampled = new ArrayList<>();
        int packageLimit = Math.min(maxPackages, Math.max(packages.size(), 1));
        for (int i = 0; i < packageLimit && i < packages.size(); i++) {
            String pkg = packages.get(i);
            all.stream()
                    .filter(e -> pkg.equals(e.packageCode()))
                    .sorted(Comparator.comparing(CliToolEntry::toolCode))
                    .limit(maxToolsPerPackage)
                    .forEach(sampled::add);
        }

        if (sampled.isEmpty()) {
            all.stream()
                    .sorted(Comparator.comparing(CliToolEntry::packageCode)
                            .thenComparing(CliToolEntry::toolCode))
                    .limit(maxToolsPerPackage * packageLimit)
                    .forEach(sampled::add);
        }

        List<SearchDocument> corpus = sampled.stream()
                .map(GoldenCorpusExporter::toCliGoldenDocument)
                .toList();
        List<CliToolEntry> benchEntries = CliGoldenBridge.toCliToolEntries(corpus);

        CliFindSearch search = CliFindSearch.build(benchEntries);
        GoldenCaseGenerator.CliCaseValidator validator = (query, expectedGoldenId) -> {
            var ranked = search.search(query, 10);
            return MetricsCalculator.hitAt1(ranked, List.of(expectedGoldenId)) >= 1.0;
        };

        List<EvalCase> cases = new ArrayList<>();
        int caseSeq = 1;
        for (int i = 0; i < sampled.size(); i++) {
            if (cases.size() >= maxTotalCases) {
                break;
            }
            CliToolEntry entry = sampled.get(i);
            String goldenId = corpus.get(i).getId();
            var generated = GoldenCaseGenerator.tryGenerateCliCase(
                    goldenId, entry, validator,
                    "auto-cli-" + String.format("%03d", caseSeq),
                    buildCliTags(entry));
            if (generated.isPresent()) {
                cases.add(generated.get());
                caseSeq++;
            }
        }

        return new EvalDataset("cli-catalog", 10, corpus, cases);
    }

    private static List<String> listCliPackages(Path toolsRoot) throws IOException {
        List<String> packages = new ArrayList<>();
        try (Stream<Path> stream = Files.list(toolsRoot)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.startsWith("system_") || name.startsWith("cli_"))
                    .sorted()
                    .forEach(packages::add);
        }
        return packages;
    }

    private static List<String> buildCliTags(CliToolEntry entry) {
        List<String> tags = new ArrayList<>();
        tags.add("auto");
        tags.add("catalog");
        String text = (entry.displayName() != null ? entry.displayName() : "")
                + " " + (entry.description() != null ? entry.description() : "");
        if (text.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)) {
            tags.add("chinese_mixed");
        } else {
            tags.add("english");
        }
        return tags;
    }

    public static String toFullGoldenYaml(EvalDataset dataset, String headerComment) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(headerComment).append("\n\n");
        sb.append("scenario: ").append(dataset.scenario()).append('\n');
        sb.append("topK: ").append(dataset.topK()).append("\n\n");
        if (dataset.scenario().startsWith("skill")) {
            sb.append(GoldenCorpusExporter.toSkillCorpusYaml(dataset.corpus()));
        } else if (dataset.scenario().startsWith("cli")) {
            sb.append(GoldenCorpusExporter.toCliCorpusYaml(dataset.corpus()));
        } else {
            sb.append(GoldenCorpusExporter.toRestCorpusYaml(dataset.corpus()));
        }
        appendCases(sb, dataset);
        return sb.toString();
    }

    public static String toFullGoldenYaml(EvalDataset dataset) {
        return toFullGoldenYaml(dataset, "Auto-generated golden draft");
    }

    private static void appendCases(StringBuilder sb, EvalDataset dataset) {
        sb.append("cases:\n");
        for (EvalCase c : dataset.cases()) {
            sb.append("  - id: ").append(c.id()).append('\n');
            sb.append("    query: ").append(yamlQuote(c.query())).append('\n');
            sb.append("    relevant: [").append(c.relevant().get(0)).append("]\n");
            if (!c.tags().isEmpty()) {
                sb.append("    tags: [").append(String.join(", ", c.tags())).append("]\n");
            }
            sb.append('\n');
        }
    }

    private static SkillInfo toBenchSkill(SkillInfo skill, String goldenId) {
        return SkillInfo.builder()
                .name(goldenId)
                .description(skill.getDescription())
                .content(skill.getContent())
                .directory(skill.getDirectory())
                .bundleId(skill.getBundleId())
                .metadata(skill.getMetadata())
                .build();
    }

    private static List<String> buildSkillTags(SkillInfo skill) {
        List<String> tags = new ArrayList<>();
        tags.add("auto");
        tags.add("catalog");
        String text = skill.getDescription() != null ? skill.getDescription() : "";
        if (text.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)) {
            tags.add("chinese_mixed");
        } else {
            tags.add("english");
        }
        return tags;
    }

    private GoldenBatchExporter() {}

    public static Map<String, Object> summarize(EvalDataset dataset) {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("corpusSize", dataset.corpus().size());
        stats.put("caseCount", dataset.cases().size());
        long chinese = dataset.cases().stream()
                .filter(c -> c.tags().contains("chinese_mixed"))
                .count();
        stats.put("chineseCases", chinese);
        stats.put("coverage", dataset.corpus().isEmpty() ? 0.0
                : (double) dataset.cases().size() / dataset.corpus().size());
        return stats;
    }

    private static boolean isCandidateOp(RestOperation op) {
        if (op == null || op.operationId() == null || op.operationId().isBlank()) {
            return false;
        }
        String text = (op.summary() != null ? op.summary() : "")
                + " " + (op.description() != null ? op.description() : "");
        return text.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)
                || (op.path() != null && op.path().contains("_"));
    }

    private static List<String> buildTags(RestOperation op) {
        List<String> tags = new ArrayList<>();
        tags.add("auto");
        tags.add("catalog");
        String text = (op.summary() != null ? op.summary() : "")
                + (op.description() != null ? op.description() : "");
        if (text.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)) {
            tags.add("chinese_mixed");
        } else {
            tags.add("english");
        }
        return tags;
    }

    private static String yamlQuote(String value) {
        if (value.contains("\n") || value.contains(":") || value.contains("#")
                || value.startsWith(" ") || value.endsWith(" ")
                || value.contains("\"")) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
        return "\"" + value + "\"";
    }
}
