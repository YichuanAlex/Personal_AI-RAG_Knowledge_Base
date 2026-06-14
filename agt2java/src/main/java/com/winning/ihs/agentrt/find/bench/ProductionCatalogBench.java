package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenBatchExporter;
import com.winning.ihs.agentrt.find.bench.EvalDataset;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 从 dgspace 加载与生产相同来源的 catalog，构建评测数据集。
 * <p>
 * CI 应优先使用本类，而非 synthetic golden yaml。
 */
public final class ProductionCatalogBench {

    public static final Path DSPACE = Paths.get("..", "dgspace").normalize();
    public static final Path DSPACE_REST = DSPACE.resolve("system/rest");
    public static final Path DSPACE_TOOLS = DSPACE.resolve("system/tools");

    private static final int REST_MAX_PARTITIONS = 12;
    private static final int REST_MAX_OPS_PER_PARTITION = 5;
    private static final int REST_MAX_CASES = 30;

    private static final int SKILL_MAX_PER_ROOT = 12;
    private static final int SKILL_MAX_CASES = 30;

    private static final int CLI_MAX_PACKAGES = 10;
    private static final int CLI_MAX_TOOLS_PER_PACKAGE = 8;
    private static final int CLI_MAX_CASES = 24;

    /** 压测：全量 REST 分区采样 */
    private static final int STRESS_REST_MAX_PARTITIONS = 33;
    private static final int STRESS_REST_MAX_OPS_PER_PARTITION = 25;
    private static final int STRESS_REST_MAX_CASES = 80;

    /** 压测：全量 Skill 采样 */
    private static final int STRESS_SKILL_MAX_PER_ROOT = 50;
    private static final int STRESS_SKILL_MAX_CASES = 40;

    /** 压测：全量 CLI 采样 */
    private static final int STRESS_CLI_MAX_PACKAGES = 20;
    private static final int STRESS_CLI_MAX_TOOLS_PER_PACKAGE = 50;
    private static final int STRESS_CLI_MAX_CASES = 40;

    /** 压测：dgspace MDT MCP 工具清单 */
    private static final int STRESS_MCP_MAX_CASES = 60;

    /** 生产规模压测：REST 全量 ~10 万 + tushare live MCP */
    public static final int SCALE_LATENCY_WARMUP = intProp("stress.latency.warmup", 10);
    public static final int SCALE_LATENCY_RUNS = intProp("stress.latency.runs", 10_000);
    public static final int SCALE_REST_MAX_CASES = intProp("stress.rest.maxCases", 200);
    public static final int SCALE_REST_MAX_OPS_TO_TRY = intProp("stress.rest.maxOpsToTry", 5_000);
    public static final int SCALE_MCP_MAX_CASES = intProp("stress.mcp.maxCases", 150);
    public static final String SCALE_REPORT_FILE = "production-scale-stress-report.md";

    private ProductionCatalogBench() {}

    private static int intProp(String key, int defaultValue) {
        String v = System.getProperty(key);
        if (v == null || v.isBlank()) {
            v = System.getenv(key.replace('.', '_').toUpperCase());
        }
        if (v == null || v.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public static boolean isDgspacePresent() {
        return Files.isDirectory(DSPACE);
    }

    public static boolean isRestCatalogPresent() {
        return Files.isDirectory(DSPACE_REST);
    }

    public static boolean isCliCatalogPresent() {
        return Files.isDirectory(DSPACE_TOOLS);
    }

    /** REST：dgspace/system/rest 多分区采样 + P-OPT 验证过的 query */
    public static EvalDataset buildRestDataset() throws IOException {
        return GoldenBatchExporter.buildSampledRestDataset(
                DSPACE_REST, REST_MAX_PARTITIONS, REST_MAX_OPS_PER_PARTITION, REST_MAX_CASES);
    }

    /** Skill：dgspace agents 下真实 SKILL.md 采样 */
    public static EvalDataset buildSkillDataset() {
        return GoldenBatchExporter.buildSampledSkillDataset(
                DSPACE, SKILL_MAX_PER_ROOT, SKILL_MAX_CASES);
    }

    /** CLI：dgspace/system/tools 真实 tool.yaml 采样 */
    public static EvalDataset buildCliDataset() throws IOException {
        return GoldenBatchExporter.buildSampledCliDataset(
                DSPACE_TOOLS, CLI_MAX_PACKAGES, CLI_MAX_TOOLS_PER_PACKAGE, CLI_MAX_CASES);
    }

    /** 压测 REST — 扩大 dgspace 采样范围 */
    public static EvalDataset buildRestStressDataset() throws IOException {
        return GoldenBatchExporter.buildSampledRestDataset(
                DSPACE_REST, STRESS_REST_MAX_PARTITIONS, STRESS_REST_MAX_OPS_PER_PARTITION,
                STRESS_REST_MAX_CASES);
    }

    /** 压测 Skill */
    public static EvalDataset buildSkillStressDataset() {
        return GoldenBatchExporter.buildSampledSkillDataset(
                DSPACE, STRESS_SKILL_MAX_PER_ROOT, STRESS_SKILL_MAX_CASES);
    }

    /** 压测 CLI */
    public static EvalDataset buildCliStressDataset() throws IOException {
        return GoldenBatchExporter.buildSampledCliDataset(
                DSPACE_TOOLS, STRESS_CLI_MAX_PACKAGES, STRESS_CLI_MAX_TOOLS_PER_PACKAGE,
                STRESS_CLI_MAX_CASES);
    }

    /** 压测 MCP — dgspace MDT 工具清单 markdown（真实 94 工具定义） */
    public static EvalDataset buildMcpStressDataset() throws IOException {
        Path toolList = DSPACE.resolve("agents/mdtms/.agent/mcp/工具清单.md");
        return GoldenBatchExporter.buildMcpDatasetFromDgspaceToolList(
                toolList, "mdt-clinical", STRESS_MCP_MAX_CASES);
    }

    public static Path mcpToolListPath() {
        return DSPACE.resolve("agents/mdtms/.agent/mcp/工具清单.md");
    }

    /** REST 全量 catalog（约 10 万 operation）+ 有限验证 case */
    public static EvalDataset buildRestFullDataset() throws IOException {
        return GoldenBatchExporter.buildFullRestDataset(
                DSPACE_REST, SCALE_REST_MAX_CASES, SCALE_REST_MAX_OPS_TO_TRY);
    }

    /** live tushare MCP（约 258 工具） */
    public static EvalDataset buildTushareLiveDataset() throws IOException {
        return GoldenBatchExporter.buildTushareLiveDataset(
                resolveTushareMcpUrl(), "tushare-mcp", SCALE_MCP_MAX_CASES);
    }

    public static String resolveTushareMcpUrl() {
        String env = System.getenv("TUSHARE_MCP_URL");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = System.getProperty("tushare.mcp.url");
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        Path localProps = Path.of("src/main/resources/application-local.properties");
        if (Files.isRegularFile(localProps)) {
            try {
                for (String line : Files.readAllLines(localProps)) {
                    line = line.strip();
                    if (line.startsWith("agentrt.mcp.tushare-mcp.url=")) {
                        return line.substring("agentrt.mcp.tushare-mcp.url=".length()).trim();
                    }
                }
            } catch (IOException ignored) {
                // fall through
            }
        }
        return "";
    }
}
