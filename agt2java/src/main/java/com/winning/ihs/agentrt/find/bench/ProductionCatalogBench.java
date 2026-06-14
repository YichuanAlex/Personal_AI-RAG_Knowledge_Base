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

    private ProductionCatalogBench() {}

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
}
