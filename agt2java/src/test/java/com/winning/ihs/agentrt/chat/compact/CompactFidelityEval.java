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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 压缩保真度评估 — 评估"压缩后效果降级了多少"，而不只是压缩率。
 * <p>
 * 方法：在 40 轮研发对话中埋 10 个可机械判分的"事实针"（数字/文件名/决策，
 * 分布在前段/中段/尾段，含 2 个埋在工具输出里），分别经 L2/L3/L4/L5 压缩后，
 * 把压缩后的上下文喂给真实模型回答 10 个探测问题，与未压缩 baseline 对比，
 * 得出每层的 [压缩率 → QA 保真率] 权衡与丢失模式。
 * <p>
 * 显式运行：mvn -o test -Dtest=CompactFidelityEval
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CompactFidelityEval {

    private static final String BASE_URL = System.getenv().getOrDefault(
            "AGENTRT_EVAL_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions");
    private static final String API_KEY = System.getenv().getOrDefault(
            "DASHSCOPE_API_KEY", "sk-32d9159dae1643468d60df41fb174ec4");
    private static final String MODEL_ID = System.getenv().getOrDefault(
            "AGENTRT_EVAL_MODEL", "glm-5.1");

    private static final String SESSION = "sess_fidelity";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15)).build();

    private boolean llmAvailable;
    private final Map<String, ProbeOutcome> outcomes = new LinkedHashMap<>();

    // ===== 事实针定义 =====

    private record Needle(String id, String position, String question, String answer) {}

    private static final List<Needle> NEEDLES = List.of(
            new Needle("N1", "前段-文本", "测试环境 PostgreSQL 数据库使用的端口号是多少？", "5433"),
            new Needle("N2", "前段-文本", "本次发布的目标版本号是什么？", "v2.7.3"),
            new Needle("N3", "前段-工具输出", "连接池配置 max-pool-size 的值是多少？", "37"),
            new Needle("N4", "中段-文本", "Redis 分布式锁的超时时间设置为多少毫秒？", "800"),
            new Needle("N5", "中段-工具输出", "慢查询日志里 order_detail 联表查询耗时多少毫秒？", "642"),
            new Needle("N6", "中段-文本", "下单接口的限流阈值是多少 QPS？", "250"),
            new Needle("N7", "中段-文本", "对话中提到内存泄漏的根因与哪个 Java 类的使用有关（未调用 remove）？", "ThreadLocal"),
            new Needle("N8", "尾段-文本", "压测后下单接口 P99 延迟是多少毫秒？", "142"),
            new Needle("N9", "尾段-文本", "本地缓存最终选型了哪个组件？", "Caffeine"),
            new Needle("N10", "尾段-文本", "新建的库存防护类文件名是什么？", "StockGuard"));

    /** 测试用例有效性自验证的泄漏上限：消融组命中数超过此值视为针设计泄漏 */
    private static final int ABLATION_LEAK_TOLERANCE = 2;

    @BeforeAll
    void warmup() {
        report("");
        report("══════════ 压缩保真度评估（压缩后效果降级测量）· " + MODEL_ID + " ══════════");
        try {
            String pong = callLlm("You are a ping responder.", "Reply with exactly: pong", 16, 30);
            llmAvailable = pong != null && pong.toLowerCase().contains("pong");
        } catch (Exception e) {
            llmAvailable = false;
            report("[warmup] LLM 不可达: " + e.getMessage());
        }
        report("[warmup] 真实模型连通: " + llmAvailable);
    }

    // ===== 各处理组 =====

    // ===== V 组：测试用例有效性自验证（消融校验，用大模型验证针-问题设计能否检测保真度） =====

    @Test
    @Order(1)
    void v1_validity_emptyContext_mustNotAnswer() {
        assumeTrue(llmAvailable);
        // 消融1：空上下文。若模型仍能答对，说明该针可被常识/猜测命中 → 测试用例无效
        List<ChatMessage> empty = List.of(
                textMsg(0, MessageInfo.MessageType.USER, "（本次对话无历史记录）", System.currentTimeMillis()));
        ProbeOutcome o = probe("V1-消融:空上下文", buildNeedleConversation(), empty);
        if (o != null) {
            report(String.format("[V1] 测试用例有效性: 空上下文命中 %d/%d（容忍 ≤%d），%s",
                    o.correct, NEEDLES.size(), ABLATION_LEAK_TOLERANCE,
                    o.correct <= ABLATION_LEAK_TOLERANCE ? "通过 — 针不可被常识猜中" : "失败 — 存在常识泄漏针"));
            assertTrue(o.correct <= ABLATION_LEAK_TOLERANCE,
                    "空上下文命中过多，针设计存在常识泄漏: " + hitNeedles(o));
        }
    }

    @Test
    @Order(2)
    void v2_validity_needleRemovedContext_mustNotAnswer() {
        assumeTrue(llmAvailable);
        // 消融2：对话结构完整但事实被抹掉。若仍答对，说明答案可由对话氛围推断 → 针无效
        List<ChatMessage> scrubbed = buildScrubbedConversation();
        ProbeOutcome o = probe("V2-消融:去针上下文", buildNeedleConversation(), scrubbed);
        if (o != null) {
            report(String.format("[V2] 测试用例有效性: 去针上下文命中 %d/%d（容忍 ≤%d），%s",
                    o.correct, NEEDLES.size(), ABLATION_LEAK_TOLERANCE,
                    o.correct <= ABLATION_LEAK_TOLERANCE ? "通过 — 答案只能来自针" : "失败 — 答案可被上下文推断"));
            assertTrue(o.correct <= ABLATION_LEAK_TOLERANCE,
                    "去针后命中过多，问题可由其余上下文推断: " + hitNeedles(o));
        }
    }

    @Test
    @Order(3)
    void a0_baseline_uncompressed() {
        assumeTrue(llmAvailable);
        // 上限校验：未压缩上下文应接近全对，否则问题/判分本身有缺陷
        List<ChatMessage> msgs = buildNeedleConversation();
        ProbeOutcome o = probe("A0-未压缩(baseline)", msgs, msgs);
        if (o != null) {
            report(String.format("[A0] 测试用例有效性: baseline 命中 %d/%d（要求 ≥8），%s",
                    o.correct, NEEDLES.size(),
                    o.correct >= 8 ? "通过 — 针在上下文时可被稳定检出" : "失败 — 问题或判分设计有缺陷"));
            assertTrue(o.correct >= 8, "baseline 命中过低，针/问题/判分设计有缺陷，丢失: "
                    + String.join(",", o.lostNeedles));
        }
    }

    @Test
    @Order(4)
    void a1_afterL2SnipCompact() {
        assumeTrue(llmAvailable);
        List<ChatMessage> original = buildNeedleConversation();
        CompactionConfig config = new CompactionConfig();
        L2SnipCompact l2 = new L2SnipCompact(config.getSnip(), config.getToolBudget().getProtectedTools());
        int tokens = L0TokenEstimatorV2.estimateTokens(original);
        List<ChatMessage> compacted = l2.compact(original, tokens, 128000).getCompactedMessages();
        probe("A1-L2逐条截断后", original, compacted);
    }

    @Test
    @Order(5)
    void a2_afterL3MicroCompact() {
        assumeTrue(llmAvailable);
        List<ChatMessage> original = buildNeedleConversation();
        CompactionConfig config = new CompactionConfig();
        // 强制计数触发：阈值降到 4，保留最近 3 条
        config.getMicro().setCompactableThreshold(4);
        config.getMicro().setKeepCompactable(3);
        L3MicroCompact l3 = new L3MicroCompact(config.getMicro());
        int tokens = L0TokenEstimatorV2.estimateTokens(original);
        List<ChatMessage> compacted = l3.compact(original, tokens, 128000).getMessages();
        probe("A2-L3微压缩后", original, compacted);
    }

    @Test
    @Order(6)
    void a3_afterL4RealLlmSummary() {
        assumeTrue(llmAvailable);
        List<ChatMessage> original = buildNeedleConversation();
        CompactionConfig config = new CompactionConfig();
        config.getAutoCompact().setUseLlmSummary(true);
        config.getAutoCompact().setTailProtection(8); // 尾段 8 条保护，前/中段进摘要

        L4LlmSummarizer realSummarizer = new L4LlmSummarizer(this::summarizeWithRealModel);
        L4AutoCompactHandler l4 = new L4AutoCompactHandler(null, realSummarizer);
        List<ChatMessage> compacted = l4.execute(original, config, SESSION);
        probe("A3-L4真实LLM摘要后", original, compacted);
    }

    @Test
    @Order(7)
    void a4_afterL5Emergency() {
        assumeTrue(llmAvailable);
        List<ChatMessage> original = buildNeedleConversation();
        CompactionConfig config = new CompactionConfig();
        L5PtlEmergencyHandler l5 = new L5PtlEmergencyHandler();
        // 用足够低的阈值迫使 L5 走完整折叠+保留路径
        L5EmergencyResult result = l5.handle(original, config.getEmergency(), 3000);
        probe("A4-L5紧急降级后", original, result.getMessages());
    }

    @Test
    @Order(9)
    void z_summaryMatrix() {
        report("");
        report("══════════ 压缩率 vs QA 保真率 汇总 ══════════");
        report(String.format("%-22s %10s %10s %12s %s", "处理组", "tokens", "压缩率", "QA保真率", "丢失的针"));
        for (Map.Entry<String, ProbeOutcome> e : outcomes.entrySet()) {
            ProbeOutcome o = e.getValue();
            report(String.format("%-22s %10d %9.1f%% %7d/%d (%3.0f%%)  %s",
                    e.getKey(), o.tokensAfter, o.compressPct, o.correct, NEEDLES.size(),
                    o.correct * 100.0 / NEEDLES.size(), String.join(",", o.lostNeedles)));
        }
        report("");
        report("各针位置: " + describeNeedlePositions());
        report("══════════ 评估结束 ══════════");
        assertTrue(outcomes.containsKey("A0-未压缩(baseline)") || !llmAvailable);
    }

    // ===== 探测与判分 =====

    private ProbeOutcome probe(String label, List<ChatMessage> original, List<ChatMessage> compacted) {
        int before = L0TokenEstimatorV2.estimateTokens(original);
        int after = L0TokenEstimatorV2.estimateTokens(compacted);

        StringBuilder questions = new StringBuilder();
        for (int i = 0; i < NEEDLES.size(); i++) {
            questions.append("Q").append(i + 1).append(": ").append(NEEDLES.get(i).question()).append("\n");
        }

        String systemPrompt = "你是问答助手。只根据下面提供的对话记录回答问题，不要使用任何外部知识。"
                + "如果记录中找不到答案，回答'未知'。严格按行输出，格式: Q1: 答案";
        String userContent = "=== 对话记录 ===\n" + renderTranscript(compacted)
                + "\n=== 问题 ===\n" + questions;

        long t0 = System.currentTimeMillis();
        String reply;
        try {
            reply = callLlm(systemPrompt, userContent, 800, 120);
        } catch (Exception e) {
            report(String.format("[%s] 探测调用失败: %s", label, e.getMessage()));
            return null;
        }
        long elapsed = System.currentTimeMillis() - t0;

        int correct = 0;
        List<String> lost = new ArrayList<>();
        for (int i = 0; i < NEEDLES.size(); i++) {
            Needle needle = NEEDLES.get(i);
            String answerSegment = extractAnswerSegment(reply, i + 1);
            boolean hit = answerSegment != null && answerSegment.contains(needle.answer());
            if (hit) correct++;
            else lost.add(needle.id() + "(" + needle.position() + ")");
        }

        double compressPct = before > 0 ? (before - after) * 100.0 / before : 0;
        report("");
        report(String.format("[%s] tokens %d → %d (压缩 %.1f%%) | QA %d/%d | 探测耗时 %d ms",
                label, before, after, compressPct, correct, NEEDLES.size(), elapsed));
        if (!lost.isEmpty()) {
            report(String.format("[%s] 丢失: %s", label, String.join(", ", lost)));
        }

        ProbeOutcome o = new ProbeOutcome();
        o.tokensAfter = after;
        o.compressPct = compressPct;
        o.correct = correct;
        o.lostNeedles = lost;
        outcomes.put(label, o);
        return o;
    }

    /**
     * 判分加固：优先按行匹配 "Qn:"；行匹配失败时回退到全文 "Qn" 标记后 80 字符窗口，
     * 避免模型换行/合并作答导致误判（baseline 校验中发现的判分缺陷）。
     */
    private static String extractAnswerSegment(String reply, int qNum) {
        String prefix1 = "Q" + qNum + ":";
        String prefix2 = "Q" + qNum + "：";
        for (String line : reply.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(prefix1) || trimmed.startsWith(prefix2)) return trimmed;
        }
        // fallback: 全文窗口
        int idx = reply.indexOf(prefix1);
        if (idx < 0) idx = reply.indexOf(prefix2);
        if (idx < 0) return null;
        int end = Math.min(reply.length(), idx + 80);
        // 截到下一个 Q 标记前，避免吞掉下一题答案
        int nextQ = reply.indexOf("Q" + (qNum + 1), idx);
        if (nextQ > idx && nextQ < end) end = nextQ;
        return reply.substring(idx, end);
    }

    private String hitNeedles(ProbeOutcome o) {
        List<String> hits = new ArrayList<>();
        for (Needle n : NEEDLES) {
            boolean lostContains = o.lostNeedles.stream().anyMatch(l -> l.startsWith(n.id() + "("));
            if (!lostContains) hits.add(n.id());
        }
        return String.join(",", hits);
    }

    private static class ProbeOutcome {
        int tokensAfter;
        double compressPct;
        int correct;
        List<String> lostNeedles = new ArrayList<>();
    }

    // ===== 带针对话构造（40 条，前/中/尾三段） =====

    /**
     * 40 条消息: 前段 idx 0-12, 中段 idx 13-29, 尾段 idx 30-39。
     * 工具消息 createdAt 全部 2h 前（绕过 L2 cacheTtl），共 12 条工具输出。
     */
    private List<ChatMessage> buildNeedleConversation() {
        List<ChatMessage> msgs = new ArrayList<>();
        long base = System.currentTimeMillis() - 2 * 60 * 60 * 1000L;
        int seq = 0;
        String filler = "我们对订单链路做了全面梳理，覆盖下单、支付回调、库存扣减、对账与告警各环节，"
                + "并补充了链路追踪埋点与慢日志采样，后续按灰度计划逐步放量验证。";

        // —— 前段 ——
        msgs.add(user(seq++, "开始排查订单服务问题。先确认环境信息。", base));
        msgs.add(assistant(seq++, "好的。测试环境 PostgreSQL 没用默认端口，端口号是 5433，请注意连接配置。" + filler, base));
        msgs.add(assistant(seq++, "本次修复计划随版本 v2.7.3 一起发布，发布窗口在周四晚。" + filler, base));
        msgs.add(tool(seq++, "read_file", "application.yml 内容:\nspring:\n  datasource:\n    hikari:\n      max-pool-size: 37\n      idle-timeout: 30000\n" + "config-line ".repeat(150), base));
        for (int i = 0; i < 9; i++) {
            msgs.add(i % 2 == 0
                    ? user(seq++, "继续，第" + seq + "步分析。" + filler, base + seq * 1000L)
                    : tool(seq++, "grep_search", "搜索结果片段" + seq + ": " + "match-line ".repeat(200), base + seq * 1000L));
        }

        // —— 中段 ——
        msgs.add(assistant(seq++, "并发扣减用 Redis 分布式锁兜底，锁超时时间定为 800 毫秒，超时即快速失败。" + filler, base + seq * 1000L));
        msgs.add(tool(seq++, "read_file", "slow-query.log 摘录:\nSELECT ... FROM order_detail JOIN ... 耗时 642 ms\n" + "slow-log-line ".repeat(200), base + seq * 1000L));
        msgs.add(assistant(seq++, "下单接口限流阈值定为 250 QPS，超过直接返回 429。" + filler, base + seq * 1000L));
        msgs.add(assistant(seq++, "内存泄漏根因找到了：自定义上下文用了 ThreadLocal 但任务结束未调用 remove，线程池复用导致堆积。" + filler, base + seq * 1000L));
        for (int i = 0; i < 13; i++) {
            msgs.add(i % 2 == 0
                    ? tool(seq++, "read_file", "代码片段" + seq + ": " + "code-line ".repeat(200), base + seq * 1000L)
                    : assistant(seq++, "第" + seq + "轮中间结论。" + filler, base + seq * 1000L));
        }

        // —— 尾段（最后 10 条） ——
        msgs.add(user(seq++, "汇总一下压测和选型结论。", base + seq * 1000L));
        msgs.add(assistant(seq++, "全链路压测完成，下单接口 P99 延迟 142 毫秒，达标。" + filler, base + seq * 1000L));
        msgs.add(assistant(seq++, "本地缓存对比了 Guava 和 Caffeine，最终选型 Caffeine，命中率和淘汰策略更优。" + filler, base + seq * 1000L));
        msgs.add(assistant(seq++, "我新建了库存防护类 StockGuard.java，封装扣减前置校验与兜底回滚。" + filler, base + seq * 1000L));
        for (int i = 0; i < 6; i++) {
            msgs.add(i % 2 == 0
                    ? user(seq++, "收到，第" + seq + "项确认。", base + seq * 1000L)
                    : assistant(seq++, "第" + seq + "项已完成并验证。" + filler, base + seq * 1000L));
        }
        return msgs;
    }

    /**
     * 去针版对话：结构与原对话完全一致，但把所有针的事实值抹掉。
     * 用于校验"问题答案只能来自针本身，无法由对话其余部分推断"。
     */
    private List<ChatMessage> buildScrubbedConversation() {
        List<ChatMessage> original = buildNeedleConversation();
        List<ChatMessage> scrubbed = new ArrayList<>(original.size());
        for (ChatMessage msg : original) {
            List<MessagePart> newParts = new ArrayList<>();
            for (MessagePart p : msg.getParts()) {
                if (p.getType() == MsgPartType.TOOL && p.getState() != null
                        && p.getState().getOutput() != null) {
                    MessagePart np = MessagePart.builder()
                            .type(MsgPartType.TOOL)
                            .id(p.getId()).sessionID(p.getSessionID()).messageID(p.getMessageID())
                            .tool(p.getTool()).callID(p.getCallID()).build();
                    np.setState(ToolState.builder()
                            .status(ToolState.ToolStatus.COMPLETED)
                            .output(scrubFacts(p.getState().getOutput())).build());
                    newParts.add(np);
                } else if (p.getText() != null) {
                    newParts.add(MessagePart.builder()
                            .type(p.getType())
                            .id(p.getId()).sessionID(p.getSessionID()).messageID(p.getMessageID())
                            .text(scrubFacts(p.getText())).build());
                } else {
                    newParts.add(p);
                }
            }
            scrubbed.add(new ChatMessage(msg.getInfo(), newParts));
        }
        return scrubbed;
    }

    private String scrubFacts(String text) {
        String result = text;
        for (Needle n : NEEDLES) {
            result = result.replace(n.answer(), "███");
        }
        return result;
    }

    private String describeNeedlePositions() {
        StringBuilder sb = new StringBuilder();
        for (Needle n : NEEDLES) {
            sb.append(n.id()).append("=").append(n.position()).append(" ");
        }
        return sb.toString();
    }

    // ===== 渲染压缩后上下文（含工具输出/占位文本，原样呈现给探测模型） =====

    private String renderTranscript(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (ChatMessage msg : messages) {
            String role = "助手";
            if (msg.getInfo() != null) {
                if (msg.getInfo().getType() == MessageInfo.MessageType.USER) role = "用户";
                else if (msg.getInfo().getType() == MessageInfo.MessageType.SYSTEM) role = "系统";
            }
            sb.append("[").append(role).append("] ");
            if (msg.getParts() != null) {
                for (MessagePart p : msg.getParts()) {
                    if (p.getText() != null) sb.append(p.getText());
                    if (p.getType() == MsgPartType.TOOL && p.getState() != null
                            && p.getState().getOutput() != null) {
                        sb.append("(工具输出: ").append(p.getState().getOutput()).append(")");
                    }
                }
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    // ===== 真实 LLM 摘要（供 L4 注入） =====

    private String summarizeWithRealModel(List<ChatMessage> messages) {
        // 与生产 CompactionAgent 提示词一致（关键事实清单 + 摘要双段式）
        String systemPrompt = com.winning.ihs.agentrt.asset.builtin.CompactionAgent.build().info().getPrompt();
        String transcript = renderTranscript(messages);
        String summary = callLlm(systemPrompt, transcript, 2048, 120);
        report("[L4-LLM] 摘要生成: 输入=" + transcript.length() + " 字符, 输出=" + summary.length() + " 字符");
        return summary;
    }

    // ===== LLM 调用 =====

    private String callLlm(String systemPrompt, String userContent, int maxTokens, int timeoutSec) {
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
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Authorization", "Bearer " + API_KEY)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("LLM HTTP " + response.statusCode());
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

    // ===== 消息构造 =====

    private ChatMessage user(int seq, String text, long ts) {
        return textMsg(seq, MessageInfo.MessageType.USER, text, ts);
    }

    private ChatMessage assistant(int seq, String text, long ts) {
        return textMsg(seq, MessageInfo.MessageType.ASSISTANT, text, ts);
    }

    private ChatMessage textMsg(int seq, MessageInfo.MessageType type, String text, long ts) {
        String id = String.format("m%03d", seq);
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type).id(id).sessionId(SESSION)
                .createdAt(ts).updatedAt(ts).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("p-" + id).sessionID(SESSION).messageID(id).text(text).build();
        return new ChatMessage(info, List.of(part));
    }

    private ChatMessage tool(int seq, String toolName, String output, long ts) {
        String id = String.format("m%03d", seq);
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT).id(id).sessionId(SESSION)
                .createdAt(ts).updatedAt(ts).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("p-tool-" + id).sessionID(SESSION).messageID(id)
                .tool(toolName).callID("c-" + id).build();
        toolPart.setState(ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED).output(output).build());
        return new ChatMessage(info, List.of(toolPart));
    }

    private static void report(String line) {
        System.out.println("FID| " + line);
    }
}
