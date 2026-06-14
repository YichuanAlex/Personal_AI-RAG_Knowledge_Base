package com.winning.ihs.agentrt.chat.orchestrate;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 自然语言意图检测 — 规则层关键词匹配。
 *
 * 在用户消息进入主循环前做轻量检测（< 1ms），判断是否应自动执行待办。
 *
 * 逻辑：
 * - 含执行词 + 不含仅生成词 → autoExecute=true
 * - 含仅生成词 + 不含执行词 → autoExecute=false
 * - plan 智能体的消息 → 跳过检测（plan 不能执行）
 *
 * 检测结果写入 pendingIntent，不阻塞消息进入主循环。
 * todo_add 完成后后端检查 pendingIntent 决定是否自动启动编排器。
 */
public final class NlIntentDetector {

    private static final Logger log = LoggerFactory.getLogger(NlIntentDetector.class);

    private NlIntentDetector() { }

    private static final List<String> EXECUTE_HINTS_ZH = List.of(
            "自动执行", "并执行", "然后执行", "开始执行", "继续执行",
            "跑起来", "跑待办", "执行待办", "自动跑", "做完",
            "完成这些", "帮我完成", "帮我做完", "自动完成"
    );
    private static final List<String> EXECUTE_HINTS_EN = List.of(
            "auto execute", "and execute", "then execute", "start executing",
            "continue executing", "run them", "auto run", "complete these",
            "finish these", "run all", "execute all"
    );

    private static final List<String> GENERATE_ONLY_HINTS_ZH = List.of(
            "生成", "列出", "添加", "规划", "帮我拆", "拆成",
            "列出待办", "生成待办", "添加待办", "先规划"
    );
    private static final List<String> GENERATE_ONLY_HINTS_EN = List.of(
            "generate", "list", "add", "plan", "create todos",
            "list todos", "plan only", "just plan"
    );

    private static final String PLAN_AGENT_NAME = "plan";

    /**
     * 检测用户消息意图，返回 ExecutionIntent（或 null）。
     */
    public static ExecutionIntent.Info detect(String userText, String agentName, String sessionId) {
        if (userText == null || userText.isBlank()) {
            return null;
        }
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        if (PLAN_AGENT_NAME.equalsIgnoreCase(agentName)) {
            return null;
        }

        String lower = userText.trim().toLowerCase();
        if (isPlanFlowRequest(lower)) {
            return null;
        }
        boolean hasExecuteHint = containsExecuteHint(lower);
        boolean hasGenerateOnlyHint = false;

        for (String hint : GENERATE_ONLY_HINTS_ZH) {
            if (lower.contains(hint)) {
                hasGenerateOnlyHint = true;
                break;
            }
        }
        if (!hasGenerateOnlyHint) {
            for (String hint : GENERATE_ONLY_HINTS_EN) {
                if (lower.contains(hint)) {
                    hasGenerateOnlyHint = true;
                    break;
                }
            }
        }

        if (hasExecuteHint) {
            log.info("NL intent detected: autoExecute=true for session {}, text snippet: {}",
                    sessionId, truncate(userText, 50));

            ExecutionIntent.Info intent = new ExecutionIntent.Info();
            intent.setSessionId(sessionId);
            intent.setAutoExecute(true);
            intent.setTrigger(ExecutionIntent.Trigger.NL_AUTO);
            intent.setScope(ExecutionIntent.Scope.ALL);
            intent.setAgent(agentName != null ? agentName : "build");

            if (lower.contains("随机") || lower.contains("random")) {
                intent.setScope(ExecutionIntent.Scope.RANDOM);
                Integer count = extractNumber(lower);
                intent.setCount(count);
            }

            return intent;
        }

        if (hasGenerateOnlyHint) {
            log.debug("NL intent detected: generate-only for session {}", sessionId);
            ExecutionIntent.Info intent = new ExecutionIntent.Info();
            intent.setSessionId(sessionId);
            intent.setAutoExecute(false);
            intent.setTrigger(ExecutionIntent.Trigger.NL_AUTO);
            intent.setScope(ExecutionIntent.Scope.ALL);
            intent.setAgent(agentName != null ? agentName : "build");
            return intent;
        }

        return null;
    }

    /** 匹配执行词，但忽略「不要/勿/别/禁止」等否定前缀（如「不要开始执行」） */
    static boolean containsExecuteHint(String lower) {
        for (String hint : EXECUTE_HINTS_ZH) {
            if (containsUnnegatedHint(lower, hint)) {
                return true;
            }
        }
        for (String hint : EXECUTE_HINTS_EN) {
            if (containsUnnegatedHint(lower, hint)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsUnnegatedHint(String lower, String hint) {
        int idx = 0;
        while (idx >= 0 && idx < lower.length()) {
            idx = lower.indexOf(hint, idx);
            if (idx < 0) {
                return false;
            }
            if (!isNegatedExecuteHint(lower, idx)) {
                return true;
            }
            idx += hint.length();
        }
        return false;
    }

    private static boolean isNegatedExecuteHint(String lower, int hintIndex) {
        int start = Math.max(0, hintIndex - 10);
        String prefix = lower.substring(start, hintIndex);
        return prefix.contains("不要")
                || prefix.contains("勿")
                || prefix.contains("别")
                || prefix.contains("禁止")
                || prefix.contains("无需")
                || prefix.contains("不能")
                || prefix.contains("do not ")
                || prefix.endsWith("don't ")
                || prefix.endsWith("dont ");
    }

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+)");
    private static final Pattern CN_NUMBER_PATTERN = Pattern.compile("(一|两|二|三|四|五|六|七|八|九|十)");

    private static Integer extractNumber(String text) {
        var matcher = NUMBER_PATTERN.matcher(text);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) { }
        }
        var cnMatcher = CN_NUMBER_PATTERN.matcher(text);
        if (cnMatcher.find()) {
            return cnNumberToInt(cnMatcher.group(1));
        }
        return null;
    }

    private static int cnNumberToInt(String cn) {
        switch (cn) {
            case "一": return 1;
            case "两", "二": return 2;
            case "三": return 3;
            case "四": return 4;
            case "五": return 5;
            case "六": return 6;
            case "七": return 7;
            case "八": return 8;
            case "九": return 9;
            case "十": return 10;
            default: return 3;
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static boolean isPlanFlowRequest(String lower) {
        return lower.contains("plan_enter")
                || lower.contains("plan_exit")
                || lower.contains("规划模式");
    }
}
