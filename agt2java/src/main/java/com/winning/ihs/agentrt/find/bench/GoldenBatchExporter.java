package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.core.skills.SkillFindSearch;
import com.winning.ihs.agentrt.core.skills.SkillGoldenBridge;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
import com.winning.ihs.agentrt.find.bench.EvalCase;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.MetricsCalculator;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.mcp.McpFindSearch;
import com.winning.ihs.agentrt.tools.mcp.McpSearchDocumentAdapter;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.stream.Collectors;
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

    /**
     * dgspace/system/rest 全量 catalog — corpus 与 cases 一一对应，目标 100% 覆盖率。
     * <p>
     * 为每条 operation 分配确定性 eval case（消歧 query 优先），复杂度 O(N)，不做 10 万次 Hit@1 全库扫描。
     * 检索质量请用 {@link #buildSampledRestDataset} 或压测门禁单独验证。
     */
    public static EvalDataset buildCompleteRestDataset(Path restRoot) throws IOException {
        List<String> partitions = listPartitionCodes(restRoot);
        if (partitions.isEmpty()) {
            return new EvalDataset("rest-catalog-full", 10, List.of(), List.of());
        }

        List<RestOperation> allOps = new ArrayList<>();
        for (String code : partitions) {
            Path dir = restRoot.resolve(code);
            allOps.addAll(RestCatalogLoader.loadPartitionFromPath(dir, code));
        }

        List<RestToolInfo> tools = allOps.stream()
                .map(RestGoldenBridge::fromOperation)
                .toList();
        List<SearchDocument> corpus = tools.stream()
                .map(RestGoldenBridge::toGoldenDocument)
                .toList();

        List<EvalCase> cases = new ArrayList<>(allOps.size());
        int caseSeq = 1;
        for (RestOperation op : allOps) {
            RestToolInfo tool = RestGoldenBridge.fromOperation(op);
            var generated = GoldenCaseGenerator.assignRestCaseStructural(
                    tool, op,
                    "auto-rest-" + String.format("%05d", caseSeq),
                    buildTags(op));
            generated.ifPresent(c -> {
                cases.add(c);
            });
            caseSeq++;
        }

        if (cases.size() != allOps.size()) {
            throw new IllegalStateException(
                    "REST complete dataset: expected " + allOps.size() + " cases, got " + cases.size());
        }

        return new EvalDataset("rest-catalog-full", 10, corpus, cases);
    }

    /** 分区内检索索引 — 供采样验证 / 压测使用 */
    static Map<String, RestFindSearch> buildPartitionSearchIndexes(List<RestToolInfo> tools) {
        Map<String, List<RestToolInfo>> byPartition = tools.stream()
                .collect(Collectors.groupingBy(RestToolInfo::partitionCode));
        Map<String, RestFindSearch> indexes = new HashMap<>();
        for (Map.Entry<String, List<RestToolInfo>> entry : byPartition.entrySet()) {
            indexes.put(entry.getKey(), RestFindSearch.build(entry.getValue()));
        }
        return indexes;
    }

    /**
     * 全量 REST catalog — 加载 dgspace 所有分区全部 operation（约 10 万级），
     * 再从中验证生成有限数量 case（避免全量 case 生成过慢）。
     */
    public static EvalDataset buildFullRestDataset(
            Path restRoot,
            int maxTotalCases,
            int maxOpsToTry) throws IOException {

        List<String> partitions = listPartitionCodes(restRoot);
        if (partitions.isEmpty()) {
            return new EvalDataset("rest-full", 10, List.of(), List.of());
        }

        List<RestOperation> allOps = new ArrayList<>();
        for (String code : partitions) {
            Path dir = restRoot.resolve(code);
            allOps.addAll(RestCatalogLoader.loadPartitionFromPath(dir, code));
        }

        List<RestToolInfo> tools = allOps.stream()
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
        int tried = 0;
        for (RestOperation op : allOps) {
            if (cases.size() >= maxTotalCases || tried >= maxOpsToTry) {
                break;
            }
            tried++;
            if (!isCandidateOp(op)) {
                continue;
            }
            RestToolInfo tool = RestGoldenBridge.fromOperation(op);
            var generated = GoldenCaseGenerator.tryGenerateRestCase(
                    tool, op, validator,
                    "auto-rest-full-" + String.format("%04d", caseSeq),
                    buildTags(op));
            if (generated.isPresent()) {
                cases.add(generated.get());
                caseSeq++;
            }
        }

        return new EvalDataset("rest-full", 10, corpus, cases);
    }

    /** 从已加载 MCP 工具列表构建 corpus + P-OPT 验证 case */
    public static EvalDataset buildMcpDatasetFromTools(
            List<McpToolInfo> tools,
            String scenario,
            int maxTotalCases) {

        if (tools == null || tools.isEmpty()) {
            return new EvalDataset(scenario != null ? scenario : "mcp-live", 10, List.of(), List.of());
        }

        List<SearchDocument> corpus = tools.stream()
                .map(McpSearchDocumentAdapter::toDocument)
                .toList();

        McpFindSearch search = McpFindSearch.build(tools);
        GoldenCaseGenerator.McpCaseValidator validator = (query, expectedGoldenId) ->
                MetricsCalculator.hitAt1(search.search(query, 10), List.of(expectedGoldenId)) >= 1.0;

        List<EvalCase> cases = new ArrayList<>();
        int caseSeq = 1;
        for (McpToolInfo tool : tools) {
            if (cases.size() >= maxTotalCases) {
                break;
            }
            var generated = GoldenCaseGenerator.tryGenerateMcpCase(
                    tool.key(), tool.originalName(), tool.description(), validator,
                    "auto-mcp-" + String.format("%04d", caseSeq),
                    buildMcpTags(tool.description(), "live"));
            if (generated.isPresent()) {
                cases.add(generated.get());
                caseSeq++;
            }
        }

        return new EvalDataset(scenario != null ? scenario : "mcp-live", 10, corpus, cases);
    }

    public static EvalDataset buildTushareLiveDataset(String mcpUrl, String clientName, int maxTotalCases)
            throws IOException {
        List<McpToolInfo> tools = LiveTushareMcpCatalog.fetchTools(mcpUrl, clientName);
        return buildMcpDatasetFromTools(tools, "tushare-live", maxTotalCases);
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

    private static final Pattern MCP_TOOL_HEADING =
            Pattern.compile("### `(\\w+)`\\s*\\n\\n\\*\\*描述\\*\\*：(.+?)(?=\\n\\n|### )", Pattern.DOTALL);

    /**
     * 从 dgspace MDT MCP 工具清单 markdown 加载真实工具 corpus，并用 P-OPT 验证 query。
     *
     * @param toolListMd dgspace/agents/mdtms/.agent/mcp/工具清单.md
     * @param clientName   与 system/mcp/mcp.yaml 一致，默认 mdt-clinical
     * @param maxTotalCases 验证 case 上限
     */
    public static EvalDataset buildMcpDatasetFromDgspaceToolList(
            Path toolListMd,
            String clientName,
            int maxTotalCases) throws IOException {

        if (toolListMd == null || !Files.isRegularFile(toolListMd)) {
            return new EvalDataset("mcp-catalog", 10, List.of(), List.of());
        }
        String md = Files.readString(toolListMd);
        String mcpClient = clientName != null && !clientName.isBlank() ? clientName : "mdt-clinical";
        String sanitizedClient = mcpClient.replaceAll("[^a-zA-Z0-9]", "_");

        List<McpToolInfo> tools = new ArrayList<>();
        Matcher matcher = MCP_TOOL_HEADING.matcher(md);
        while (matcher.find()) {
            String toolName = matcher.group(1).trim();
            String description = matcher.group(2).trim().replaceAll("\\s+", " ");
            String toolKey = sanitizedClient + "_" + toolName;
            tools.add(new McpToolInfo(toolKey, toolName, mcpClient, description, null));
        }

        return buildMcpDatasetFromTools(tools, "mcp-catalog", maxTotalCases);
    }

    private static List<String> buildMcpTags(String description) {
        return buildMcpTags(description, "dgspace");
    }

    private static List<String> buildMcpTags(String description, String source) {
        List<String> tags = new ArrayList<>();
        tags.add("auto");
        tags.add("catalog");
        tags.add(source);
        String text = description != null ? description : "";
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
