package com.winning.ihs.agentrt.core.gurad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 循环护栏 — 检测 LLM 用相同工具+相同参数重复调用并持续失败的死循环模式。
 *
 * 检测逻辑（参考 hermes-agent 实现）：
 * - 每次工具调用前计算 SHA256(toolName + serializedArgs)
 * - 相同签名连续失败次数达到阈值时：
 *   - 第 3 次：注入警告到工具返回结果
 *   - 第 5 次：硬拦截，工具不调用，直接返回错误
 *
 * 成功调用会重置该签名的计数器。
 */
public class ToolGuardrail implements AgentGuard {

    private static final Logger log = LoggerFactory.getLogger(ToolGuardrail.class);

    public static volatile ToolGuardrail INSTANCE = new ToolGuardrail();

    @Override
    public String guardId() {
        return "tool-guardrail";
    }

    private static final int WARN_AT = 3;
    private static final int HARD_STOP_AT = 5;

    // sessionId → GuardContext（同一会话内的工具调用累计）
    private final Map<String, GuardContext> contexts = new ConcurrentHashMap<>();

    public record GuardResult(boolean blocked, String message) {
        public static GuardResult ALLOW = new GuardResult(false, null);

        public static GuardResult blocked(String msg) {
            return new GuardResult(true, msg);
        }

        public static GuardResult warn(String msg) {
            return new GuardResult(false, msg);
        }
    }

    /**
     * 检查是否允许本次工具调用。
     *
     * @param sessionId 会话 ID（同一会话内累计计数）
     * @param toolName  工具名称
     * @param argsJson  工具参数 JSON
     * @return GuardResult（ALLOW / warn / blocked）
     */
    public GuardResult check(String sessionId, String toolName, String argsJson) {
        String signature = sha256(toolName + "::" + (argsJson != null ? argsJson : ""));
        GuardContext ctx = contexts.computeIfAbsent(sessionId, k -> new GuardContext());
        int count = ctx.record(signature);

        if (count >= HARD_STOP_AT) {
            String msg = "[HARD STOP] Tool " + toolName + " called " + count
                    + " times with the same input and continuing to fail. "
                    + "Move on or try a different approach.";
            log.warn("ToolGuardrail hard stop: sessionId={}, tool={}, count={}", sessionId, toolName, count);
            return GuardResult.blocked(msg);
        }
        if (count >= WARN_AT) {
            String msg = "[WARNING] This is the " + count + "th attempt with the same input. "
                    + "The tool keeps returning errors. Consider changing your approach.";
            log.info("ToolGuardrail warning: sessionId={}, tool={}, count={}", sessionId, toolName, count);
            return GuardResult.warn(msg);
        }
        return GuardResult.ALLOW;
    }

    /**
     * 工具调用成功后重置该签名的计数。
     *
     * @param sessionId 会话 ID
     * @param toolName  工具名称
     * @param argsJson  工具参数 JSON
     */
    public void recordSuccess(String sessionId, String toolName, String argsJson) {
        String sig = sha256(toolName + "::" + (argsJson != null ? argsJson : ""));
        GuardContext ctx = contexts.get(sessionId);
        if (ctx != null) {
            ctx.reset(sig);
        }
    }

    /**
     * 清理会话上下文（会话结束时调用，避免内存泄漏）。
     *
     * @param sessionId 会话 ID
     */
    public void clear(String sessionId) {
        contexts.remove(sessionId);
    }

    /** SHA256 哈希，用于工具签名 */
    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return input; // fallback: 直接用原始字符串
        }
    }

    /** 单个会话的护栏上下文 — 跟踪最近一次签名的连续失败次数 */
    static class GuardContext {
        private String lastSignature;
        private int consecutiveSameInputFailures = 0;

        synchronized int record(String signature) {
            if (signature.equals(lastSignature)) {
                consecutiveSameInputFailures++;
            } else {
                lastSignature = signature;
                consecutiveSameInputFailures = 1;
            }
            return consecutiveSameInputFailures;
        }

        synchronized void reset(String signature) {
            if (signature.equals(lastSignature)) {
                consecutiveSameInputFailures = 0;
            }
        }
    }
}
