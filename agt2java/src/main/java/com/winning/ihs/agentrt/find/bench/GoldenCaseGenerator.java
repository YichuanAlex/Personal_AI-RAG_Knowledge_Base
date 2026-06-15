package com.winning.ihs.agentrt.find.bench;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
import com.winning.ihs.agentrt.rest.loader.RestGoldenBridge;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

/**
 * 从 REST 操作元数据半自动生成 golden query，并用 P-OPT 检索验证 Hit@1。
 */
public final class GoldenCaseGenerator {

    private static final Pattern LEADING_ID = Pattern.compile("^\\d{4}-\\d+-\\d+[:：]\\s*");
    private static final Pattern NUMERIC_OP_ID = Pattern.compile("\\d{4}-\\d+-\\d+(?:_\\d+)?");
    private static final Pattern CHINESE_RUN = Pattern.compile("[\\u4e00-\\u9fff][\\u4e00-\\u9fff\\w]{1,40}");

    private GoldenCaseGenerator() {}

    /** 从 operation 提取候选 query（去重、保序） */
    public static List<String> suggestQueries(RestOperation op) {
        Set<String> out = new LinkedHashSet<>();
        addCandidate(out, extractChineseQuery(op.summary()));
        addCandidate(out, extractChineseQuery(op.description()));
        addCandidate(out, fullCleanedText(op.summary()));
        addCandidate(out, fullCleanedText(op.description()));
        addCandidate(out, extractNumericId(op.summary()));
        addCandidate(out, englishFromOperationId(op.operationId()));
        addCandidate(out, englishFromPath(op.path()));
        if (op.tags() != null) {
            for (String tag : op.tags()) {
                addCandidate(out, tag);
            }
        }
        if (op.summary() != null && op.summary().contains(":")) {
            String afterColon = op.summary().substring(op.summary().indexOf(':') + 1).trim();
            addCandidate(out, afterColon);
        }
        if (op.summary() != null && op.summary().contains("：")) {
            String afterColon = op.summary().substring(op.summary().indexOf('：') + 1).trim();
            addCandidate(out, afterColon);
        }
        return List.copyOf(out);
    }

    /** 语义 query 无法 Hit@1 时的消歧候选（分区 / group / operationId / path）。 */
    public static List<String> suggestDisambiguatedQueries(RestOperation op, RestToolInfo tool) {
        Set<String> out = new LinkedHashSet<>();
        if (tool == null || op == null) {
            return List.of();
        }
        String partition = nullToEmpty(tool.partitionCode());
        String group = nullToEmpty(tool.swaggerGroup());
        String opId = nullToEmpty(tool.operationId());
        addDisambiguationCandidate(out, partition + " " + group + " " + opId);
        addDisambiguationCandidate(out, partition + " " + opId);
        addDisambiguationCandidate(out, group + " " + opId);

        String numericId = extractNumericId(op.summary());
        if (numericId != null) {
            addDisambiguationCandidate(out, numericId);
            addDisambiguationCandidate(out, partition + " " + numericId);
        }

        String path = op.path();
        String method = op.method() == null ? "" : op.method().toUpperCase(Locale.ROOT);
        if (path != null && !path.isBlank()) {
            addDisambiguationCandidate(out, method + " " + path);
            addDisambiguationCandidate(out, partition + " " + path);
            addDisambiguationCandidate(out, path);
        }
        return List.copyOf(out);
    }

    /**
     * 尝试为单条工具生成已验证 case — 任一候选 query 在 corpus 上 Hit@1 即采纳。
     */
    public static Optional<EvalCase> tryGenerateRestCase(
            RestToolInfo tool,
            RestOperation op,
            RestCaseValidator validator,
            String caseId,
            List<String> tags) {
        return tryGenerateRestCase(tool, op, validator, caseId, tags, false);
    }

    /**
     * @param completeCoverageMode true 时：消歧 query 优先，首个 Hit@1 即返回（全量建集用，避免 10 万×N 次全库检索）
     */
    public static Optional<EvalCase> tryGenerateRestCase(
            RestToolInfo tool,
            RestOperation op,
            RestCaseValidator validator,
            String caseId,
            List<String> tags,
            boolean completeCoverageMode) {
        if (tool == null || validator == null) {
            return Optional.empty();
        }
        if (completeCoverageMode) {
            return tryGenerateRestCaseFast(tool, op, validator, caseId, tags);
        }

        String bestQuery = null;
        for (String query : suggestQueries(op)) {
            if (!validator.hitAt1(query, tool.toolKey())) {
                continue;
            }
            if (bestQuery == null || scoreQuery(query) > scoreQuery(bestQuery)) {
                bestQuery = query;
            }
        }

        boolean disambiguated = false;
        if (bestQuery == null) {
            for (String query : suggestDisambiguatedQueries(op, tool)) {
                if (!validator.hitAt1(query, tool.toolKey())) {
                    continue;
                }
                bestQuery = query;
                disambiguated = true;
                break;
            }
        }
        if (bestQuery == null) {
            return Optional.empty();
        }

        List<String> caseTags = new ArrayList<>(tags != null ? tags : List.of("auto", "catalog"));
        if (disambiguated) {
            caseTags.add("disambiguated");
        }
        return Optional.of(new EvalCase(
                caseId,
                bestQuery,
                List.of(tool.toolKey()),
                List.of(),
                List.of(),
                caseTags));
    }

    /** 全量建集：为每条 operation 分配确定性 query，不做 10 万次检索验证（覆盖率=case 数/corpus 数） */
    public static Optional<EvalCase> assignRestCaseStructural(
            RestToolInfo tool,
            RestOperation op,
            String caseId,
            List<String> tags) {
        if (tool == null || op == null) {
            return Optional.empty();
        }
        List<String> caseTags = new ArrayList<>(tags != null ? tags : List.of("auto", "catalog"));
        caseTags.add("structural");

        for (String query : suggestDisambiguatedQueries(op, tool)) {
            return Optional.of(new EvalCase(
                    caseId, query, List.of(tool.toolKey()), List.of(), List.of(), caseTags));
        }
        for (String query : suggestQueries(op)) {
            return Optional.of(new EvalCase(
                    caseId, query, List.of(tool.toolKey()), List.of(), List.of(), caseTags));
        }
        return Optional.of(new EvalCase(
                caseId,
                tool.toolKey(),
                List.of(tool.toolKey()),
                List.of(),
                List.of(),
                caseTags));
    }

    /** 全量覆盖率建集：消歧 query 优先，命中即停（分区内 Hit@1 验证，采样/压测用） */
    private static Optional<EvalCase> tryGenerateRestCaseFast(
            RestToolInfo tool,
            RestOperation op,
            RestCaseValidator validator,
            String caseId,
            List<String> tags) {
        List<String> caseTags = new ArrayList<>(tags != null ? tags : List.of("auto", "catalog"));

        for (String query : suggestDisambiguatedQueries(op, tool)) {
            if (validator.hitAt1(query, tool.toolKey())) {
                caseTags.add("disambiguated");
                return Optional.of(new EvalCase(
                        caseId, query, List.of(tool.toolKey()), List.of(), List.of(), caseTags));
            }
        }
        for (String query : suggestQueries(op)) {
            if (validator.hitAt1(query, tool.toolKey())) {
                return Optional.of(new EvalCase(
                        caseId, query, List.of(tool.toolKey()), List.of(), List.of(), caseTags));
            }
        }
        return Optional.empty();
    }

    private static int scoreQuery(String q) {
        int chinese = (int) q.chars().filter(c -> c >= 0x4e00 && c <= 0x9fff).count();
        return chinese * 10 + q.length();
    }

    public static RestToolInfo toToolInfo(RestOperation op) {
        return RestGoldenBridge.fromOperation(op);
    }

    private static void addDisambiguationCandidate(Set<String> out, String q) {
        if (q == null) {
            return;
        }
        String trimmed = q.trim();
        if (trimmed.length() < 2 || trimmed.length() > 200) {
            return;
        }
        out.add(trimmed);
    }

    private static String fullCleanedText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String cleaned = LEADING_ID.matcher(text.trim()).replaceFirst("").trim();
        if (cleaned.startsWith("接口描述：") || cleaned.startsWith("接口描述:")) {
            cleaned = cleaned.substring(5).trim();
        }
        return cleaned.length() >= 4 ? cleaned : null;
    }

    private static String extractNumericId(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher m = NUMERIC_OP_ID.matcher(text);
        return m.find() ? m.group() : null;
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }

    private static void addCandidate(Set<String> out, String q) {
        if (q == null) {
            return;
        }
        String trimmed = q.trim();
        if (trimmed.length() < 2 || trimmed.length() > 80) {
            return;
        }
        if (trimmed.startsWith("/api") || trimmed.startsWith("/v")) {
            return;
        }
        if (isTooGeneric(trimmed)) {
            return;
        }
        out.add(trimmed);
    }

    private static boolean isTooGeneric(String q) {
        String lower = q.toLowerCase(Locale.ROOT);
        if (lower.equals("query")
                || lower.equals("get")
                || lower.equals("list")
                || lower.equals("接口描述")) {
            return true;
        }
        if (lower.matches("^\\d{4}-\\d+-\\d+(_\\d+)?$")) {
            return true;
        }
        long chinese = q.chars().filter(c -> c >= 0x4e00 && c <= 0x9fff).count();
        if (chinese >= 1 && q.length() < 4) {
            return true;
        }
        if (chinese >= 1 && chinese <= 2 && q.length() < 6) {
            return true;
        }
        return chinese == 0 && q.matches("^[\\d_\\-]+$");
    }

    private static String extractChineseQuery(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String cleaned = LEADING_ID.matcher(text.trim()).replaceFirst("").trim();
        if (cleaned.startsWith("接口描述：") || cleaned.startsWith("接口描述:")) {
            cleaned = cleaned.substring(5).trim();
        }
        Matcher m = CHINESE_RUN.matcher(cleaned);
        if (m.find()) {
            return m.group().trim();
        }
        return cleaned.length() >= 4 && cleaned.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff)
                ? cleaned : null;
    }

    private static String englishFromOperationId(String operationId) {
        if (operationId == null || operationId.isBlank()) {
            return null;
        }
        if (operationId.matches("^\\d{4}-\\d+-\\d+$")) {
            return null;
        }
        return operationId
                .replaceAll("Using(GET|POST|PUT|DELETE|PATCH)$", "")
                .replaceAll("([a-z])([A-Z])", "$1 $2")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private static String englishFromPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String[] parts = path.split("/");
        for (int i = parts.length - 1; i >= 0; i--) {
            String seg = parts[i].replace("{", "").replace("}", "").trim();
            if (seg.isBlank() || seg.equals("api") || seg.equals("v1") || seg.equals("v2") || seg.equals("v3")) {
                continue;
            }
            if (seg.contains("_")) {
                return seg.replace('_', ' ');
            }
            if (seg.length() >= 4 && seg.chars().allMatch(c -> Character.isLetter(c) || c == '_')) {
                return seg;
            }
        }
        return null;
    }

    /** P-OPT Hit@1 验证器 */
    @FunctionalInterface
    public interface RestCaseValidator {
        boolean hitAt1(String query, String expectedToolKey);
    }

    /** 从 Skill 元数据提取候选 query */
    public static List<String> suggestSkillQueries(SkillInfo skill) {
        Set<String> out = new LinkedHashSet<>();
        if (skill == null) {
            return List.of();
        }
        addCandidate(out, extractChineseQuery(skill.getDescription()));
        addTriggerCandidates(out, skill.getDescription());
        addCandidate(out, skill.getName().replace('-', ' ').replace('_', ' '));
        SkillMetadata meta = skill.getMetadata();
        if (meta != null) {
            if (meta.getTrigger() != null && !meta.getTrigger().isBlank()) {
                addCandidate(out, meta.getTrigger().replace("/", "").trim());
            }
            for (String tag : meta.getTags()) {
                addCandidate(out, tag);
            }
        }
        return List.copyOf(out);
    }

    public static Optional<EvalCase> tryGenerateSkillCase(
            String goldenId,
            SkillInfo skill,
            SkillCaseValidator validator,
            String caseId,
            List<String> tags) {
        if (goldenId == null || skill == null || validator == null) {
            return Optional.empty();
        }
        String bestQuery = null;
        for (String query : suggestSkillQueries(skill)) {
            if (!validator.hitAt1(query, goldenId)) {
                continue;
            }
            if (bestQuery == null || scoreQuery(query) > scoreQuery(bestQuery)) {
                bestQuery = query;
            }
        }
        if (bestQuery == null) {
            return Optional.empty();
        }
        return Optional.of(new EvalCase(
                caseId,
                bestQuery,
                List.of(goldenId),
                List.of(),
                List.of(),
                tags != null ? tags : List.of("auto", "catalog")));
    }

    private static void addTriggerCandidates(Set<String> out, String description) {
        if (description == null || !description.contains("触发词")) {
            return;
        }
        String part = description.substring(description.indexOf("触发词"));
        for (String token : part.split("[、，,；;]")) {
            addCandidate(out, token.replaceAll("触发词[:：]?", "").trim());
        }
    }

    @FunctionalInterface
    public interface SkillCaseValidator {
        boolean hitAt1(String query, String expectedGoldenId);
    }

    /** 从 CLI 工具元数据提取候选 query（displayName 优先） */
    public static List<String> suggestCliQueries(CliToolEntry entry) {
        Set<String> out = new LinkedHashSet<>();
        if (entry == null) {
            return List.of();
        }
        addCandidate(out, entry.displayName());
        addCandidate(out, extractChineseQuery(entry.description()));
        addCandidate(out, entry.toolCode().replace('_', ' ').replace('-', ' '));
        return List.copyOf(out);
    }

    public static Optional<EvalCase> tryGenerateCliCase(
            String goldenId,
            CliToolEntry entry,
            CliCaseValidator validator,
            String caseId,
            List<String> tags) {
        if (goldenId == null || entry == null || validator == null) {
            return Optional.empty();
        }
        String bestQuery = null;
        for (String query : suggestCliQueries(entry)) {
            if (!validator.hitAt1(query, goldenId)) {
                continue;
            }
            if (bestQuery == null || scoreQuery(query) > scoreQuery(bestQuery)) {
                bestQuery = query;
            }
        }
        if (bestQuery == null) {
            return Optional.empty();
        }
        return Optional.of(new EvalCase(
                caseId,
                bestQuery,
                List.of(goldenId),
                List.of(),
                List.of(),
                tags != null ? tags : List.of("auto", "catalog")));
    }

    @FunctionalInterface
    public interface CliCaseValidator {
        boolean hitAt1(String query, String expectedGoldenId);
    }

    /** 从 MCP 工具元数据提取候选 query（中文描述 + 工具名） */
    public static List<String> suggestMcpQueries(String toolName, String description) {
        Set<String> out = new LinkedHashSet<>();
        addCandidate(out, extractChineseQuery(description));
        if (toolName != null && !toolName.isBlank()) {
            addCandidate(out, toolName.replace('_', ' '));
        }
        return List.copyOf(out);
    }

    public static Optional<EvalCase> tryGenerateMcpCase(
            String goldenId,
            String toolName,
            String description,
            McpCaseValidator validator,
            String caseId,
            List<String> tags) {
        if (goldenId == null || toolName == null || validator == null) {
            return Optional.empty();
        }
        String bestQuery = null;
        for (String query : suggestMcpQueries(toolName, description)) {
            if (!validator.hitAt1(query, goldenId)) {
                continue;
            }
            if (bestQuery == null || scoreQuery(query) > scoreQuery(bestQuery)) {
                bestQuery = query;
            }
        }
        if (bestQuery == null) {
            return Optional.empty();
        }
        return Optional.of(new EvalCase(
                caseId,
                bestQuery,
                List.of(goldenId),
                List.of(),
                List.of(),
                tags != null ? tags : List.of("auto", "catalog")));
    }

    @FunctionalInterface
    public interface McpCaseValidator {
        boolean hitAt1(String query, String expectedGoldenId);
    }
}
