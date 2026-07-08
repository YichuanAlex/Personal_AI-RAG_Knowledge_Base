package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.ingest.HierarchicalChunker;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ChunkQualityBenchmark — 切块质量基准，类比 ParseGoldenBenchmark。
 *
 * <p>用 3 篇代表性文档跑 HierarchicalChunker，产出并断言切块质量指标。
 * 每篇的结果写入 target/chunk-benchmark/<doc>-report.md 供人肉查阅。
 */
@Tag("eval")
class ChunkQualityBenchmark {

    private final HierarchicalChunker chunker = new HierarchicalChunker();

    // ============ 文档 1: 纯文本层级 md ============

    @Test
    void doc1_plainTextHierarchical() throws Exception {
        String docName = "plain-text-hierarchical";
        List<DocumentBlock> blocks = buildPlainTextHierarchicalBlocks();
        ParsedArtifact artifact = makeArtifact(docName, blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, ChunkOptions.HIERARCHICAL);

        Metrics m = computeMetrics(blocks, chunks, ChunkOptions.HIERARCHICAL, "plain text hierarchical doc");
        assertAllMetrics(m, docName);
        writeReport(docName, m);
    }

    // ============ 文档 2: 含表格文档 ============

    @Test
    void doc2_tableDocument() throws Exception {
        String docName = "table-document";
        List<DocumentBlock> blocks = buildTableBlocks();
        // 小 maxTokensHardLimit 以触发 table split
        ChunkOptions opts = new ChunkOptions(500, 0, true, true, 200, 0.12, true, true);
        ParsedArtifact artifact = makeArtifact(docName, blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, opts);

        Metrics m = computeMetrics(blocks, chunks, opts, "table document with split");
        assertAllMetrics(m, docName);
        // (d) 表格 split 段重复表头
        assertTrue(m.tableHeaderRepeated, "Table header should be repeated in split chunks. doc=" + docName);
        writeReport(docName, m);
    }

    // ============ 文档 3: 多页文档含 header/footer ============

    @Test
    void doc3_multiPageWithHeaderFooter() throws Exception {
        String docName = "multi-page";
        List<DocumentBlock> blocks = buildMultiPageBlocks();
        ParsedArtifact artifact = makeArtifact(docName, blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, ChunkOptions.HIERARCHICAL);

        Metrics m = computeMetrics(blocks, chunks, ChunkOptions.HIERARCHICAL, "multi-page with header/footer");
        assertAllMetrics(m, docName);
        writeReport(docName, m);
    }

    // ============ 构建块数据 ============

    private List<DocumentBlock> buildPlainTextHierarchicalBlocks() {
        // Each section needs ~1500 chars (~500 tokens) to reach sizeTokens=500
        return List.of(
            // Level 1: 概述
            block("h1", DocumentBlock.BlockType.HEADING, 1, 0, "概述", List.of("概述")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 1,
                repeat("本文档描述了系统架构与设计原则。系统采用微服务架构，包括网关、认证、业务三个核心层。"
                    + "每个服务独立部署，通过 gRPC 通信。网关层负责请求路由、限流和认证转发；认证层处理 OAuth2.0"
                    + "和 JWT 令牌的签发与验证；业务层实现具体的业务逻辑。系统采用事件驱动架构，通过消息队列解耦"
                    + "服务间依赖，支持异步处理和最终一致性。日志收集使用 ELK 栈，链路追踪集成 Jaeger。", 30),
                List.of("概述")),
            // Level 1: 安装指南
            block("h2", DocumentBlock.BlockType.HEADING, 1, 2, "安装指南", List.of("安装指南")),
            block("t2", DocumentBlock.BlockType.TEXT, 1, 3,
                repeat("首先安装 JDK 17 和 Maven 3.8+。确保 JAVA_HOME 环境变量正确配置为 JDK 17 的安装路径。"
                    + "推荐使用 SDKMAN 管理 JDK 版本，支持多版本切换。下载并安装 IntelliJ IDEA 2024.1 或以上版本"
                    + "以获得最佳的开发体验，安装 Lombok 插件和 Spring Assistant 插件。然后克隆代码仓库执行"
                    + "mvn clean install 编译所有模块，首次编译需下载依赖包，耗时约 3-5 分钟。", 15),
                List.of("安装指南")),
            // Level 2: 配置 (子标题)
            block("h3", DocumentBlock.BlockType.HEADING, 1, 4, "配置", List.of("安装指南", "配置")),
            block("t3", DocumentBlock.BlockType.TEXT, 1, 5,
                repeat("编辑 application.yml 文件，配置数据库连接信息包括 URL、用户名、密码和连接池参数。"
                    + "配置 Redis 地址、端口和密码。配置日志级别，开发环境建议 DEBUG，生产环境 INFO。"
                    + "配置服务注册中心地址、配置中心地址和消息队列连接信息。生产环境需额外配置 SSL 证书"
                    + "路径和密码，配置监控告警接收地址，配置日志聚合服务地址。", 15),
                List.of("安装指南", "配置")),
            // Level 2: 部署 (子标题)
            block("h4", DocumentBlock.BlockType.HEADING, 1, 6, "部署", List.of("安装指南", "部署")),
            block("t4", DocumentBlock.BlockType.TEXT, 1, 7,
                repeat("使用 Docker Compose 部署所有服务。运行 docker-compose up -d 启动全部服务。"
                    + "使用 docker-compose logs -f 查看实时日志。使用 docker-compose down 停止服务。"
                    + "Kubernetes 部署使用 kubectl apply -f k8s/ 部署到集群。支持滚动更新策略，maxSurge 为 25%，"
                    + "maxUnavailable 为 0，确保更新期间服务不中断。", 15),
                List.of("安装指南", "部署")),
            // Level 1: API 参考
            block("h5", DocumentBlock.BlockType.HEADING, 1, 8, "API 参考", List.of("API 参考")),
            block("t5", DocumentBlock.BlockType.TEXT, 1, 9,
                repeat("所有 API 通过网关统一暴露，路径前缀为 /api/v1。使用 JWT 进行身份认证，令牌有效期 24 小时。"
                    + "刷新令牌有效期 7 天。API 响应格式统一为 {code, message, data}。分页接口返回 {items, total, page, size}。"
                    + "接口限制每 IP 每分钟 100 次请求，超出返回 429 状态码。", 15),
                List.of("API 参考")),
            // Level 2: 用户管理
            block("h6", DocumentBlock.BlockType.HEADING, 1, 10, "用户管理", List.of("API 参考", "用户管理")),
            block("t6", DocumentBlock.BlockType.TEXT, 1, 11,
                repeat("POST /api/v1/users 创建用户，请求体包含用户名、邮箱、手机号和角色ID。GET /api/v1/users"
                    + "查询用户列表，支持分页、模糊搜索和状态筛选。GET /api/v1/users/{id} 查询用户详情。"
                    + "PUT /api/v1/users/{id} 更新用户信息。DELETE /api/v1/users/{id} 删除用户。", 15),
                List.of("API 参考", "用户管理")),
            // Level 3: 角色权限 (三级标题)
            block("h7", DocumentBlock.BlockType.HEADING, 1, 12, "角色权限", List.of("API 参考", "用户管理", "角色权限")),
            block("t7", DocumentBlock.BlockType.TEXT, 1, 13,
                repeat("支持管理员、编辑者、查看者三种角色。权限通过 RBAC 模型控制，基于角色的访问控制使得权限管理"
                    + "更加灵活和安全。每个角色关联一组权限，权限包括创建、读取、更新、删除四种操作。管理员拥有所有权限，"
                    + "编辑者可以创建和修改内容，查看者只能浏览。支持自定义角色和权限组合。", 15),
                List.of("API 参考", "用户管理", "角色权限"))
        );
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder(s.length() * n);
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    private List<DocumentBlock> buildTableBlocks() {
        String tableHeader = "| 姓名 | 年龄 | 科室 | 诊断 | 入院日期 | 主治医师 |";
        String tableSeparator = "|---|---|---|---|---|---|";
        String tableRow1 = "| 张三 | 45 | 内科 | 高血压 | 2026-01-15 | 王医生 |";
        String tableRow2 = "| 李四 | 38 | 外科 | 骨折 | 2026-01-16 | 赵医生 |";

        StringBuilder longTable = new StringBuilder(tableHeader + "\n" + tableSeparator + "\n" + tableRow1 + "\n" + tableRow2);
        for (int i = 0; i < 60; i++) {
            longTable.append("\n").append("| 测试用户").append(i)
                .append(" | ").append(20 + (i % 40))
                .append(" | 科室").append(i % 6)
                .append(" | 诊断描述").append(i)
                .append(" | 2026-01-").append(String.format("%02d", (i % 28) + 1))
                .append(" | 医生").append(i % 10).append(" |");
        }
        String longTableMd = longTable.toString();

        return List.of(
            block("h1", DocumentBlock.BlockType.HEADING, 1, 0, "患者列表", List.of("患者列表")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 1,
                "以下是当前住院患者信息，包含基本情况、科室分布和治疗医师。", List.of("患者列表")),
            block("tab1", DocumentBlock.BlockType.TABLE, 1, 2, longTableMd, List.of("患者列表")),
            block("h2", DocumentBlock.BlockType.HEADING, 1, 3, "统计信息", List.of("统计信息")),
            block("t2", DocumentBlock.BlockType.TEXT, 1, 4,
                "总计 63 名住院患者。内科最多，占 35%。平均年龄 42 岁。", List.of("统计信息"))
        );
    }

    private List<DocumentBlock> buildMultiPageBlocks() {
        String reportBody = repeat("本年度报告总结了公司 2025 年的运营情况、财务表现和战略进展。全年营收同比增长 25%，"
            + "净利润增长 18%。新增客户 1200 家。营业收入达到 15.6 亿元，其中 SaaS 业务贡献 8.2 亿元。"
            + "2026 年将重点推进 AI 能力建设，计划推出智能客服和数据分析平台。海外市场拓展方面，"
            + "已确定东南亚为首要目标市场，预计 Q2 进入。", 20);
        return List.of(
            // Page 1
            block("hdr1", DocumentBlock.BlockType.HEADER, 1, 0, "机密 - 年度报告 2025", List.of()),
            block("h1", DocumentBlock.BlockType.HEADING, 1, 1, "第一章 执行摘要", List.of("第一章 执行摘要")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 2, reportBody, List.of("第一章 执行摘要")),
            block("t2", DocumentBlock.BlockType.TEXT, 1, 3, reportBody, List.of("第一章 执行摘要")),
            block("pn1", DocumentBlock.BlockType.PAGE_NUMBER, 1, 4, "1", List.of()),
            // Page 2
            block("hdr2", DocumentBlock.BlockType.HEADER, 2, 5, "机密 - 年度报告 2025", List.of()),
            block("h2", DocumentBlock.BlockType.HEADING, 2, 6, "第二章 财务分析", List.of("第二章 财务分析")),
            block("t3", DocumentBlock.BlockType.TEXT, 2, 7, reportBody, List.of("第二章 财务分析")),
            block("h3", DocumentBlock.BlockType.HEADING, 2, 8, "2.1 收入构成", List.of("第二章 财务分析", "2.1 收入构成")),
            block("t4", DocumentBlock.BlockType.TEXT, 2, 9, reportBody, List.of("第二章 财务分析", "2.1 收入构成")),
            block("t5", DocumentBlock.BlockType.LIST, 2, 10, reportBody, List.of("第二章 财务分析", "2.1 收入构成")),
            block("ftr1", DocumentBlock.BlockType.FOOTER, 2, 11, "第 2 页", List.of()),
            // Page 3
            block("hdr3", DocumentBlock.BlockType.HEADER, 3, 12, "机密 - 年度报告 2025", List.of()),
            block("h4", DocumentBlock.BlockType.HEADING, 3, 13, "第三章 未来展望", List.of("第三章 未来展望")),
            block("t6", DocumentBlock.BlockType.TEXT, 3, 14, reportBody, List.of("第三章 未来展望")),
            block("t7", DocumentBlock.BlockType.TEXT, 3, 15, reportBody, List.of("第三章 未来展望")),
            block("ftr2", DocumentBlock.BlockType.FOOTER, 3, 16, "第 3 页", List.of()),
            // REJECTED block — should be excluded from text-loss check
            block("rej1", DocumentBlock.BlockType.TEXT, 3, 17, "",
                List.of(), DocumentBlock.BlockQuality.REJECTED)
        );
    }

    // ============ 指标计算 ============

    record Metrics(
        String docName,
        String description,
        int totalBlocks,
        int nonRejectedBlocks,
        int totalChunks,
        // (a)
        boolean zeroTextLoss,
        Set<String> lostTexts,
        // (b)
        boolean allUnderHardLimit,
        int maxTokensObserved,
        int hardLimitTokens,
        // (c)
        boolean lineageComplete,
        Set<String> orphanChunks,
        // (d) — table 相关
        boolean tableHeaderRepeated,
        // (e)
        boolean headingPathNonEmpty,
        // (f)
        double avgTokens,
        int effectiveSize,
        int shortChunkCount,
        double shortChunkRatio,
        boolean avgInRange,
        boolean shortRatioOk,
        // 汇总
        boolean allPassed
    ) {}

    private Metrics computeMetrics(List<DocumentBlock> blocks, List<HierarchicalChunk> chunks,
                                    ChunkOptions opts, String description) {
        int hardLimit = opts.effectiveMaxTokens();
        int sizeTokens = opts.sizeTokens();

        // (a) 零文本丢失
        Set<String> blockTexts = blocks.stream()
            .filter(b -> b.quality() != DocumentBlock.BlockQuality.REJECTED)
            .map(DocumentBlock::text)
            .filter(t -> t != null && !t.isBlank())
            .collect(Collectors.toSet());
        String allContent = chunks.stream().map(HierarchicalChunk::content).collect(Collectors.joining("\n"));
        Set<String> lostTexts = new LinkedHashSet<>();
        for (String bt : blockTexts) {
            String core = bt.length() > 20 ? bt.substring(0, 20) : bt;
            if (!allContent.contains(core)) {
                lostTexts.add(core);
            }
        }
        boolean zeroTextLoss = lostTexts.isEmpty();

        // (b) 无 chunk 超 hard limit
        int maxTokens = 0;
        boolean allUnderHardLimit = true;
        for (HierarchicalChunk c : chunks) {
            int tokens = estimateTokens(c.content());
            if (tokens > maxTokens) maxTokens = tokens;
            if (tokens > hardLimit + 10) {
                allUnderHardLimit = false;
            }
        }

        // (c) parent-child lineage 完整、无 orphan
        Map<String, HierarchicalChunk> byId = new HashMap<>();
        for (HierarchicalChunk c : chunks) {
            byId.put("chunk_" + c.seq(), c);
        }
        Set<String> orphanChunks = new LinkedHashSet<>();
        boolean lineageComplete = true;
        for (HierarchicalChunk child : chunks) {
            if (child.parentChunkId() == null) continue;
            if (!byId.containsKey(child.parentChunkId())) {
                orphanChunks.add("chunk_" + child.seq() + " -> missing parent " + child.parentChunkId());
                lineageComplete = false;
                continue;
            }
            HierarchicalChunk parent = byId.get(child.parentChunkId());
            if (!parent.childrenChunkIds().contains("chunk_" + child.seq())) {
                orphanChunks.add("parent " + child.parentChunkId() + " doesn't list child chunk_" + child.seq());
                lineageComplete = false;
            }
        }

        // (d) 表格 split 段重复表头
        boolean hasTableBlock = blocks.stream().anyMatch(b -> b.type() == DocumentBlock.BlockType.TABLE);
        boolean tableHeaderRepeated = true;
        if (hasTableBlock) {
            long tableChunksWithHeader = chunks.stream()
                .filter(c -> c.content().contains("姓名")
                    && c.content().contains("年龄")
                    && c.content().contains("科室"))
                .count();
            tableHeaderRepeated = tableChunksWithHeader >= 2;
        }

        // (e) headingPath 非空
        boolean headingPathNonEmpty = chunks.stream()
            .anyMatch(c -> c.headingPath() != null && !c.headingPath().isEmpty());

        // (f) token 分布
        // 使用 effectiveMaxTokens 作为基准，因为 table doc 有自定义 hardLimit
        int effectiveSize = opts.effectiveMaxTokens();
        double avgTokens = chunks.stream()
            .mapToInt(c -> estimateTokens(c.content()))
            .average().orElse(0);
        long shortChunkCount = chunks.stream()
            .mapToInt(c -> estimateTokens(c.content()))
            .filter(t -> t < effectiveSize * 0.4)
            .count();
        double shortChunkRatio = chunks.isEmpty() ? 0 : (double) shortChunkCount / chunks.size();
        boolean avgInRange = avgTokens >= effectiveSize * 0.4 && avgTokens <= effectiveSize;
        boolean shortRatioOk = shortChunkRatio < 0.30;

        boolean allPassed = zeroTextLoss && allUnderHardLimit && lineageComplete
            && tableHeaderRepeated && headingPathNonEmpty && avgInRange && shortRatioOk;

        return new Metrics(
            "", description,
            blocks.size(), blockTexts.size(), chunks.size(),
            zeroTextLoss, lostTexts,
            allUnderHardLimit, maxTokens, hardLimit,
            lineageComplete, orphanChunks,
            tableHeaderRepeated,
            headingPathNonEmpty,
            avgTokens, effectiveSize, (int) shortChunkCount, shortChunkRatio,
            avgInRange, shortRatioOk,
            allPassed
        );
    }

    private void assertAllMetrics(Metrics m, String docName) {
        assertTrue(m.zeroTextLoss, docName + ": (a) zero text loss failed. Lost texts: " + m.lostTexts);
        assertTrue(m.allUnderHardLimit, docName + ": (b) token limit exceeded. Max=" + m.maxTokensObserved + " limit=" + m.hardLimitTokens);
        assertTrue(m.lineageComplete, docName + ": (c) lineage broken. " + m.orphanChunks);
        assertTrue(m.headingPathNonEmpty, docName + ": (e) headingPath empty on all chunks");
        assertTrue(m.avgInRange, docName + ": (f) avg tokens " + String.format("%.1f", m.avgTokens)
            + " not in [" + (m.effectiveSize * 0.4) + ", " + m.effectiveSize + "]");
        assertTrue(m.shortRatioOk, docName + ": (f) short chunk ratio " + String.format("%.2f", m.shortChunkRatio)
            + " >= 0.30 (" + m.shortChunkCount + "/" + m.totalChunks + ")");
    }

    // ============ 报告写入 ============

    private void writeReport(String docName, Metrics m) throws IOException {
        Path reportDir = Path.of("target", "chunk-benchmark");
        Files.createDirectories(reportDir);
        Path reportFile = reportDir.resolve(docName + "-report.md");

        String report = buildReport(docName, m);
        Files.writeString(reportFile, report);
    }

    private String buildReport(String docName, Metrics m) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Chunk Quality Benchmark Report\n\n");
        sb.append("**Doc**: ").append(docName).append("\n");
        sb.append("**Description**: ").append(m.description).append("\n");
        sb.append("**Date**: ").append(Instant.now()).append("\n\n");

        sb.append("## Overview\n\n");
        sb.append("| Metric | Value |\n");
        sb.append("|---|---|\n");
        sb.append("| Total Blocks | ").append(m.totalBlocks).append(" |\n");
        sb.append("| Non-Rejected Blocks | ").append(m.nonRejectedBlocks).append(" |\n");
        sb.append("| Total Chunks | ").append(m.totalChunks).append(" |\n");
        sb.append("| All Passed | ").append(m.allPassed).append(" |\n\n");

        sb.append("## Metrics Detail\n\n");
        sb.append("### (a) Zero Text Loss\n");
        sb.append("- **Pass**: ").append(m.zeroTextLoss).append("\n");
        if (!m.lostTexts.isEmpty()) {
            sb.append("- **Lost Texts**: ").append(m.lostTexts).append("\n");
        }
        sb.append("\n");

        sb.append("### (b) Token Hard Limit\n");
        sb.append("- **Pass**: ").append(m.allUnderHardLimit).append("\n");
        sb.append("- **Max Tokens Observed**: ").append(m.maxTokensObserved).append("\n");
        sb.append("- **Hard Limit**: ").append(m.hardLimitTokens).append("\n\n");

        sb.append("### (c) Parent-Child Lineage\n");
        sb.append("- **Pass**: ").append(m.lineageComplete).append("\n");
        if (!m.orphanChunks.isEmpty()) {
            sb.append("- **Orphans**: ").append(m.orphanChunks).append("\n");
        }
        sb.append("\n");

        sb.append("### (d) Table Header Repeat\n");
        sb.append("- **Pass**: ").append(m.tableHeaderRepeated).append("\n\n");

        sb.append("### (e) Heading Path Non-Empty\n");
        sb.append("- **Pass**: ").append(m.headingPathNonEmpty).append("\n\n");

        sb.append("### (f) Token Distribution\n");
        sb.append("- **Avg Tokens**: ").append(String.format("%.1f", m.avgTokens)).append("\n");
        sb.append("- **Size Tokens**: ").append(m.effectiveSize).append("\n");
        sb.append("- **Expected Range**: [").append(m.effectiveSize * 0.4).append(", ").append(m.effectiveSize).append("]\n");
        sb.append("- **Avg In Range**: ").append(m.avgInRange).append("\n");
        sb.append("- **Short Chunks (< 40% sizeTokens)**: ").append(m.shortChunkCount)
            .append("/").append(m.totalChunks).append(" (")
            .append(String.format("%.1f", m.shortChunkRatio * 100)).append("%)\n");
        sb.append("- **Short Ratio < 30%**: ").append(m.shortRatioOk).append("\n\n");

        sb.append("## Verdict\n\n");
        if (m.allPassed) {
            sb.append("**PASS** — All 6 metrics passed.\n");
        } else {
            sb.append("**FAIL** — One or more metrics failed.\n");
        }

        return sb.toString();
    }

    // ============ 辅助方法 ============

    private static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return Math.max(1, text.length() / 3);
    }

    private static DocumentBlock block(String id, DocumentBlock.BlockType type, int page,
                                        int order, String text, List<String> headingPath) {
        return new DocumentBlock(id, type, page, order, text, text, null, null,
            headingPath, null, Map.of(), DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static DocumentBlock block(String id, DocumentBlock.BlockType type, int page,
                                        int order, String text, List<String> headingPath,
                                        DocumentBlock.BlockQuality quality) {
        return new DocumentBlock(id, type, page, order, text, text, null, null,
            headingPath, null, Map.of(), quality);
    }

    private static ParsedArtifact makeArtifact(String docName, List<DocumentBlock> blocks) {
        return new ParsedArtifact(
            "benchmark-" + docName, docName + ".md", "text/markdown", "benchmark", "1", null,
            blocks.stream().mapToInt(DocumentBlock::pageNumber).max().orElse(1),
            null, null, null, null, null, null,
            blocks, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }
}