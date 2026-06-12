package com.winning.ihs.agentrt.chat.compact;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 五层压缩管道真实模型评估 — 连接 DashScope 真实端点，对 L1~L5 逐层与全链路评估。
 * <p>
 * 不参与常规测试套件（类名不以 Test 结尾），显式运行：
 * mvn -o test -Dtest=CompactPipelineRealModelEval
 * <p>
 * 评估场景：
 * S1 巨型工具结果（L1 截断主导）
 * S2 多条陈旧中等工具结果（L2/L3 主导）
 * S3 纯文本长对话 + 真实 LLM L4 摘要（核心场景：摘要质量/时延/压缩率）
 * S4 PTL_ERROR 入口（L5 紧急降级）
 * S5 生产阈值下逐层贡献分解（规则 L4，不耗 LLM）
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CompactPipelineRealModelEval {

    // ===== 真实模型配置（与 agentrt-default.properties 对齐，可被环境变量覆盖） =====
    private static final String BASE_URL = System.getenv().getOrDefault(
            "AGENTRT_EVAL_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions");
    private static final String API_KEY = System.getenv().getOrDefault(
            "DASHSCOPE_API_KEY", "sk-32d9159dae1643468d60df41fb174ec4");
    private static final String MODEL_ID = System.getenv().getOrDefault(
            "AGENTRT_EVAL_MODEL", "glm-5.1");

    private static final String SESSION = "sess_real_eval";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private static boolean llmAvailable = false;
    private static final List<String> REPORT = new ArrayList<>();
    private static final AtomicInteger LLM_CALLS = new AtomicInteger();
    private static final AtomicLong LLM_TOTAL_MS = new AtomicLong();
    private static volatile String lastLlmSummary = "";

    @BeforeAll
    void warmup() {
        report("");
        report("══════════ 压缩管道真实模型评估 · " + MODEL_ID + " ══════════");
        long t0 = System.currentTimeMillis();
        try {
            String pong = callLlm("You are a ping responder.", "Reply with exactly: pong", 16);
            llmAvailable = pong != null && !pong.isBlank();
            report(String.format("[warmup] 真实模型连通: %s (%d ms, 返回=%s)",
                    llmAvailable, System.currentTimeMillis() - t0, truncate(pong, 40)));
        } catch (Exception e) {
            llmAvailable = false;
            report("[warmup] 真实模型不可达: " + e.getMessage() + " — S3 将降级为规则摘要");
        }
    }

    // ===== S1: 巨型工具结果 → L1 截断主导 =====

    @Test
    @Order(1)
    void s1_hugeToolResult_l1Dominates() {
        CompactionConfig config = evalConfig();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(userMsg("u1", "请分析这个仓库的全部依赖关系", now()));
        messages.add(assistantToolMsg("a1", "grep_search", "依赖扫描结果:\n" + "com.example.dep ".repeat(40000), oldTs()));
        messages.add(userMsg("u2", "好的，继续", now()));

        EvalResult r = runPipeline("S1-巨型工具结果", messages, config, EntryPoint.PRE_CHECK);

        assertNotNull(r.result);
        assertTrue(r.tokensAfter < r.tokensBefore, "S1 压缩后 token 应下降");
        report(String.format("[S1] 结论: L1 窗口比例截断 %s生效（巨型工具输出 %d 字符）",
                r.result.getLayerReached() <= 2 ? "早层" : "深层", 40000 * 16));
    }

    // ===== S2: 多条陈旧中等工具结果 → L2/L3 主导 =====

    @Test
    @Order(2)
    void s2_manyStaleToolResults_l2l3Dominate() {
        CompactionConfig config = evalConfig();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(userMsg("u1", "排查订单服务的内存泄漏问题", oldTs()));
        for (int i = 0; i < 12; i++) {
            messages.add(assistantToolMsg("a" + i, "read_file",
                    "文件内容片段 OrderService.java 第" + i + "段:\n" + "heapdump-data-".repeat(800), oldTs()));
        }
        messages.add(userMsg("u2", "汇总一下发现", now()));
        messages.add(assistantTextMsg("afinal", "初步定位到 ThreadLocal 未清理导致泄漏。", now()));

        EvalResult r = runPipeline("S2-多陈旧工具结果", messages, config, EntryPoint.PRE_CHECK);

        assertNotNull(r.result);
        assertTrue(r.tokensAfter < r.tokensBefore, "S2 压缩后 token 应下降");
    }

    // ===== S3: 纯文本长对话 + 真实 LLM L4 摘要 =====

    @Test
    @Order(3)
    void s3_longTextConversation_realLlmL4Summary() {
        CompactionConfig config = evalConfig();
        config.getAutoCompact().setUseLlmSummary(llmAvailable);
        config.getAutoCompact().setTailProtection(6);

        List<ChatMessage> messages = buildSeededConversation();
        // 种子事实，用于检验摘要保真度
        List<String> seedFacts = List.of("OrderService", "Redis", "库存扣减", "幂等");

        EvalResult r = runPipeline("S3-长对话LLM摘要", messages, config, EntryPoint.PRE_CHECK);

        assertNotNull(r.result);
        if (llmAvailable && r.result.getLayerReached() >= 4) {
            int hit = 0;
            String summary = lastLlmSummary;
            for (String fact : seedFacts) {
                if (summary.contains(fact)) hit++;
            }
            report(String.format("[S3] LLM 摘要事实保真: %d/%d 个种子事实命中 | 摘要长度=%d 字符",
                    hit, seedFacts.size(), summary.length()));
            report("[S3] LLM 摘要原文: " + truncate(summary, 300));

            // 质量校验器复核（tailProtection 与 L4 配置对齐）
            CompactQualityChecker checker = new CompactQualityChecker();
            QualityCheckResult q = checker.check(messages, r.result.getResultMessages(),
                    config.getQuality(), evalModelLimit(), config.getAutoCompact().getAutoCompactBuffer(),
                    config.getAutoCompact().getTailProtection());
            report(String.format("[S3] QualityChecker: passed=%s, 关键词覆盖=%.1f%%, integrity=%s, tail=%s",
                    q.isPassed(), q.getCoverageRatio() * 100, q.isIntegrityPassed(), q.isTailProtectionPassed()));
        } else {
            report("[S3] 未到达 L4 或 LLM 不可用，layer=" + r.result.getLayerReached());
        }
    }

    // ===== S4: PTL_ERROR 入口 → L5 =====

    @Test
    @Order(4)
    void s4_ptlError_l5Emergency() {
        CompactionConfig config = evalConfig();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(userMsg("u1", "继续执行剩余任务", oldTs()));
        for (int i = 0; i < 8; i++) {
            messages.add(assistantTextMsg("a" + i, "超长输出段落 " + "PTL溢出内容数据".repeat(2000), oldTs()));
        }

        EvalResult r = runPipeline("S4-PTL紧急降级", messages, config, EntryPoint.PTL_ERROR);

        assertNotNull(r.result);
        report(String.format("[S4] L5 结果: fatal=%s, 残留 token=%d (阈值=%d)",
                r.result.isFatal(), r.tokensAfter, r.threshold));
    }

    // ===== S5: 生产阈值逐层贡献分解（规则 L4，不耗 LLM） =====

    @Test
    @Order(5)
    void s5_productionThreshold_perLayerBreakdown() {
        CompactionConfig config = new CompactionConfig(); // 生产默认: 0.80/13000
        config.getAutoCompact().setUseLlmSummary(false);
        int modelLimit = 128000;

        List<ChatMessage> messages = buildProductionScaleConversation();
        int t0 = L0TokenEstimatorV2.estimateTokens(messages);

        // L1
        L1ToolBudgetHandler l1 = new L1ToolBudgetHandler();
        List<ChatMessage> afterL1 = l1.execute(messages, config, modelLimit);
        int t1 = L0TokenEstimatorV2.estimateTokens(afterL1);

        // L2
        L2SnipCompact l2 = new L2SnipCompact(config.getSnip(), config.getToolBudget().getProtectedTools());
        List<ChatMessage> afterL2 = l2.compact(afterL1, t1, modelLimit).getCompactedMessages();
        int t2 = L0TokenEstimatorV2.estimateTokens(afterL2);

        // L3
        L3MicroCompact l3 = new L3MicroCompact(config.getMicro());
        List<ChatMessage> afterL3 = l3.compact(afterL2, t2, modelLimit).getMessages();
        int t3 = L0TokenEstimatorV2.estimateTokens(afterL3);

        // L4（规则摘要）
        L4AutoCompactHandler l4 = new L4AutoCompactHandler();
        List<ChatMessage> afterL4 = l4.execute(afterL3, config, SESSION);
        int t4 = L0TokenEstimatorV2.estimateTokens(afterL4);

        // L5
        L5PtlEmergencyHandler l5 = new L5PtlEmergencyHandler();
        OverflowDetector det = new OverflowDetector();
        int threshold = det.calculateThreshold(modelLimit, EntryPoint.PRE_CHECK, config);
        L5EmergencyResult l5r = l5.handle(afterL3, config.getEmergency(), threshold);
        int t5 = L0TokenEstimatorV2.estimateTokens(l5r.getMessages());

        report("");
        report("[S5] 生产阈值 (128k×0.80−13000=89400) 逐层贡献分解:");
        report(String.format("  原始:          %8d tokens (%d 条消息)", t0, messages.size()));
        report(String.format("  L1 工具预算:   %8d tokens (省 %5.1f%%)", t1, pct(t0, t1)));
        report(String.format("  L2 逐条截断:   %8d tokens (再省 %5.1f%%)", t2, pct(t1, t2)));
        report(String.format("  L3 微压缩:     %8d tokens (再省 %5.1f%%)", t3, pct(t2, t3)));
        report(String.format("  L4 规则摘要:   %8d tokens (再省 %5.1f%%, %d 条)", t4, pct(t3, t4), afterL4.size()));
        report(String.format("  L5 紧急降级:   %8d tokens (自L3直跳, %d 条, fatal=%s)", t5, l5r.getMessages().size(), l5r.isFatal()));
        report(String.format("  阈值:          %8d tokens", threshold));

        assertTrue(t4 <= t3, "L4 不应放大 token");
    }

    // ===== 管道执行与度量 =====

    private EvalResult runPipeline(String label, List<ChatMessage> messages,
                                   CompactionConfig config, EntryPoint entry) {
        L4LlmSummarizer realSummarizer = new L4LlmSummarizer(this::summarizeWithRealModel);
        L4CompactionCircuitBreaker breaker = new L4CompactionCircuitBreaker(
                config.getAutoCompact().getMaxConsecutiveFailures());

        CompactPipeline pipeline = new CompactPipeline(
                new L1ToolBudgetHandler(),
                new L2SnipCompact(config.getSnip(), config.getToolBudget().getProtectedTools()),
                new L3MicroCompact(config.getMicro()),
                new L4AutoCompactHandler(breaker, realSummarizer),
                breaker,
                new L5PtlEmergencyHandler(),
                new PostCompactRecovery(),
                new CompactQualityChecker(),
                new OverflowDetector());

        OverflowDetector det = new OverflowDetector();
        int modelLimit = evalModelLimit();
        int threshold = det.calculateThreshold(modelLimit, entry, config);
        int before = L0TokenEstimatorV2.estimateTokens(messages);
        int beforeNeutral = L0TokenEstimatorV2.estimateTokensNeutral(messages);

        long t0 = System.currentTimeMillis();
        PipelineResult result = pipeline.execute(messages, config, entry, MODEL_ID, SESSION);
        long elapsed = System.currentTimeMillis() - t0;

        int after = L0TokenEstimatorV2.estimateTokens(result.getResultMessages());
        report("");
        report(String.format("[%s] 入口=%s | 层级=L%d | 耗时=%d ms | fatal=%s", label, entry,
                result.getLayerReached(), elapsed, result.isFatal()));
        report(String.format("[%s] tokens: %d → %d (压缩率 %.1f%%) | 中性估算=%d | 阈值=%d | 消息 %d → %d 条",
                label, before, after, pct(before, after), beforeNeutral, threshold,
                messages.size(), result.getResultMessages().size()));

        EvalResult er = new EvalResult();
        er.result = result;
        er.tokensBefore = before;
        er.tokensAfter = after;
        er.threshold = threshold;
        er.elapsedMs = elapsed;
        return er;
    }

    private static class EvalResult {
        PipelineResult result;
        int tokensBefore;
        int tokensAfter;
        int threshold;
        long elapsedMs;
    }

    // ===== 真实模型调用（DashScope compatible-mode，纯 HttpClient 不依赖 Spring 上下文） =====

    private String summarizeWithRealModel(List<ChatMessage> messages) {
        if (!llmAvailable) {
            throw new IllegalStateException("LLM unavailable, fallback to rule summary");
        }
        String systemPrompt =
                "总结本次对话中完成的工作。像 Pull Request 描述那样写。\n\n规则:\n"
                + "- 最多 5 句\n- 描述所做的变更与关键结论，保留文件名/组件名等关键事实\n"
                + "- 用第一人称写\n- 不要提出新问题";
        StringBuilder transcript = new StringBuilder();
        for (ChatMessage msg : messages) {
            String role = msg.getInfo() != null && msg.getInfo().getType() == MessageInfo.MessageType.USER
                    ? "用户" : "助手";
            transcript.append("[").append(role).append("] ");
            if (msg.getParts() != null) {
                for (MessagePart p : msg.getParts()) {
                    if (p.getText() != null) transcript.append(p.getText());
                    if (p.getType() == MsgPartType.TOOL && p.getState() != null
                            && p.getState().getOutput() != null) {
                        transcript.append("(工具输出:").append(truncate(p.getState().getOutput(), 500)).append(")");
                    }
                }
            }
            transcript.append("\n");
        }

        long t0 = System.currentTimeMillis();
        String summary = callLlm(systemPrompt, transcript.toString(), 1024);
        long elapsed = System.currentTimeMillis() - t0;
        LLM_CALLS.incrementAndGet();
        LLM_TOTAL_MS.addAndGet(elapsed);
        lastLlmSummary = summary;
        report(String.format("[L4-LLM] 真实摘要调用: 输入=%d 字符, 输出=%d 字符, 耗时=%d ms",
                transcript.length(), summary.length(), elapsed));
        return summary;
    }

    private String callLlm(String systemPrompt, String userContent, int maxTokens) {
        try {
            ObjectNode body = MAPPER.createObjectNode();
            body.put("model", MODEL_ID);
            body.put("max_tokens", maxTokens);
            body.put("enable_thinking", false);
            ArrayNode msgs = body.putArray("messages");
            msgs.addObject().put("role", "system").put("content", systemPrompt);
            msgs.addObject().put("role", "user").put("content", userContent);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL))
                    .timeout(Duration.ofSeconds(180))
                    .header("Authorization", "Bearer " + API_KEY)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("LLM HTTP " + response.statusCode()
                        + ": " + truncate(response.body(), 300));
            }
            JsonNode root = MAPPER.readTree(response.body());
            String text = root.path("choices").path(0).path("message").path("content").asText();
            if (text == null || text.isBlank()) {
                throw new IllegalStateException("Empty LLM content");
            }
            return text.trim();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("LLM call failed: " + e.getMessage(), e);
        }
    }

    // ===== 评估配置：缩小阈值以可控成本触发深层（窗口语义不变） =====

    /** 评估用缩小阈值: ratio=0.05, buffer=0 → threshold = 128000×0.05 = 6400 tokens */
    private CompactionConfig evalConfig() {
        CompactionConfig config = new CompactionConfig();
        config.getOverflow().setPreCheckRatio(0.05);
        config.getOverflow().setPostCheckRatio(0.06);
        config.getAutoCompact().setAutoCompactBuffer(0);
        config.getAutoCompact().setUseLlmSummary(false);
        config.getAutoCompact().setTailProtection(6);
        return config;
    }

    private int evalModelLimit() {
        return L0TokenEstimatorV2.getModelTokenLimit(MODEL_ID);
    }

    // ===== 数据构造 =====

    /** S3: 带种子事实的真实风格研发对话（约 1.6 万字符，触发 6400 阈值并到 L4） */
    private List<ChatMessage> buildSeededConversation() {
        List<ChatMessage> messages = new ArrayList<>();
        long base = oldTs();
        String[] topics = {
                "我们先看 OrderService 的库存扣减逻辑，当前在高并发下出现超卖，怀疑是 Redis 分布式锁粒度太粗。",
                "我检查了 deductStock 方法，锁是按商品维度加的，但扣减和落库不在同一事务里，存在窗口期。",
                "建议改成 Lua 脚本原子扣减，Redis 内一次完成判断与扣减，再异步落库对账。",
                "另外下单接口需要幂等，当前重复提交会生成两笔订单，需要加幂等令牌。",
                "幂等令牌用 userId+skuId+clientToken 做键，写入 Redis SETNX，过期时间 10 分钟。",
                "我已实现 Lua 脚本 stock_deduct.lua 并接入 OrderService，压测 2000 并发无超卖。",
                "对账任务用 XXL-Job 每 5 分钟比对 Redis 与 DB 库存差异，差异写入 stock_diff 表告警。",
                "还有个遗留问题：库存回滚在订单取消时偶发失败，需要补偿队列兜底重试。"
        };
        for (int round = 0; round < 20; round++) {
            String topic = topics[round % topics.length];
            messages.add(userMsg("u" + round, "第" + round + "轮: " + topic + " 请继续分析并给出方案细节。", base + round * 60_000L));
            messages.add(assistantTextMsg("a" + round,
                    "第" + round + "轮分析: " + topic + " 详细展开如下——"
                    + "实现层面需要兼顾原子性、幂等与可观测性，结合压测数据持续校准参数，"
                    + "同时保证 Redis 与数据库的最终一致性，关键路径埋点上报延迟分布，"
                    + "对慢路径增加熔断与降级开关，配合灰度发布逐步放量验证稳定性。".repeat(30),
                    base + round * 60_000L + 30_000L));
        }
        return messages;
    }

    /** S5: 生产规模混合会话（约 14 万 token，超 89400 阈值） */
    private List<ChatMessage> buildProductionScaleConversation() {
        List<ChatMessage> messages = new ArrayList<>();
        long base = oldTs();
        for (int i = 0; i < 40; i++) {
            messages.add(userMsg("pu" + i, "生产排查第" + i + "轮：分析服务日志与指标数据，定位慢查询和锁竞争。", base + i * 60_000L));
            messages.add(assistantToolMsg("pa" + i, "read_file",
                    "日志片段" + i + ": " + "slow-query-trace-lock-contention-".repeat(900), base + i * 60_000L + 10_000L));
            messages.add(assistantTextMsg("pt" + i,
                    "第" + i + "轮结论：慢查询集中在 order_detail 联表，建议加复合索引并拆分大事务。".repeat(20),
                    base + i * 60_000L + 20_000L));
        }
        return messages;
    }

    // ===== 消息构造辅助 =====

    private ChatMessage userMsg(String id, String text, long ts) {
        return textMessage(id, MessageInfo.MessageType.USER, text, ts);
    }

    private ChatMessage assistantTextMsg(String id, String text, long ts) {
        return textMessage(id, MessageInfo.MessageType.ASSISTANT, text, ts);
    }

    private ChatMessage textMessage(String id, MessageInfo.MessageType type, String text, long ts) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type).id(id).sessionId(SESSION)
                .createdAt(ts).updatedAt(ts).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part-" + id).sessionID(SESSION)
                .messageID(id).text(text).build();
        return new ChatMessage(info, List.of(part));
    }

    private ChatMessage assistantToolMsg(String id, String toolName, String output, long ts) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId(SESSION)
                .createdAt(ts).updatedAt(ts).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part-tool-" + id).sessionID(SESSION)
                .messageID(id).tool(toolName).callID("call-" + id).build();
        toolPart.setState(ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build());
        return new ChatMessage(info, List.of(toolPart));
    }

    // ===== 工具方法 =====

    private static long now() { return System.currentTimeMillis(); }

    private static long oldTs() { return System.currentTimeMillis() - 2 * 60 * 60 * 1000L; }

    private static double pct(int before, int after) {
        if (before <= 0) return 0;
        return (before - after) * 100.0 / before;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        String oneLine = s.replace("\n", " ");
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max) + "...";
    }

    private static void report(String line) {
        REPORT.add(line);
        System.out.println("EVAL| " + line);
    }

    @Test
    @Order(99)
    void z_printFinalReport() {
        report("");
        report(String.format("[汇总] 真实 LLM 调用 %d 次, 总耗时 %d ms", LLM_CALLS.get(), LLM_TOTAL_MS.get()));
        report("══════════ 评估结束 ══════════");
    }
}
