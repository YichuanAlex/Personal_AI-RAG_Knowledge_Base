package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plan 模式轮次守卫：任务类用户输入必须以 todo_add 待办列表收束，不能用长文报告代替。
 * 执行推动逻辑已移除——前端编排器驱动 todo 状态推进。
 */
public final class PlanTurnGuard {

    private static final int MAX_TODO_NUDGES_PER_TURN = 3;
    private static final int MAX_FINAL_REPORT_NUDGES = 1;

    private static final Pattern QUOTED_CONTENT_ZH = Pattern.compile("「([^」]+)」");

    private static final Pattern EXPLICIT_PLAN_EXIT = Pattern.compile(
            "(只调用\\s*plan_exit|only\\s+call\\s+plan_exit|call\\s+plan_exit|执行\\s*plan_exit|然后执行\\s*plan_exit|then\\s+plan_exit)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern OUTPUT_TODO_LIST = Pattern.compile(
            "(?:输出|output)[:：\\s]+([^。；;\\n]+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern EXPLICIT_TODO_ADD = Pattern.compile(
            "(只调用\\s*todo_add|only\\s+call\\s+todo_add|call\\s+todo_add\\s+once)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern TODO_GENERATION_COUNT = Pattern.compile(
            "(\\d+|[一二两三四五六七八九十]+)\\s*(?:个|条|项)?\\s*待办",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern TODO_GENERATION_COUNT_EN = Pattern.compile(
            "(?:generate|create|make)\\s+(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)\\s+(?:todo|task)s?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Map<String, Integer> CN_COUNT = new HashMap<>();

    static {
        CN_COUNT.put("一", 1);
        CN_COUNT.put("二", 2);
        CN_COUNT.put("两", 2);
        CN_COUNT.put("三", 3);
        CN_COUNT.put("四", 4);
        CN_COUNT.put("五", 5);
        CN_COUNT.put("六", 6);
        CN_COUNT.put("七", 7);
        CN_COUNT.put("八", 8);
        CN_COUNT.put("九", 9);
        CN_COUNT.put("十", 10);
    }

    private static final Map<String, Integer> EN_COUNT = Map.of(
            "one", 1, "two", 2, "three", 3, "four", 4, "five", 5,
            "six", 6, "seven", 7, "eight", 8, "nine", 9, "ten", 10);

    private static final Pattern NON_TASK_TURN = Pattern.compile(
            "^(你好|您好|嗨|hi|hello|hey|谢谢|感谢|好的|ok|okay|嗯|行|收到|继续|知道了|明白了|没问题|"
                    + "你是谁|你是啥|你是什么|你叫什么|你的名字|"
                    + "介绍一下你自己|介绍下你自己|自我介绍|"
                    + "你能做什么|你会什么|你能干什么|你负责什么|你有什么用|"
                    + "what are you|who are you|what can you do|introduce yourself)"
                    + "[\\s!！。?？~～]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private PlanTurnGuard() {
    }

    public static boolean isPlanAgent(String agentName) {
        return agentName != null && "plan".equalsIgnoreCase(agentName.trim());
    }

    public static boolean isConversationalOnly(String userText) {
        if (userText == null) return true;
        String trimmed = userText.strip();
        if (trimmed.isEmpty()) return false;
        if (trimmed.length() <= 2) return true;
        return NON_TASK_TURN.matcher(trimmed).matches();
    }

    public static boolean isExplicitPlanExitRequest(String userText) {
        return userText != null && EXPLICIT_PLAN_EXIT.matcher(userText).find();
    }

    public static boolean hasPendingTodos(String sessionId) {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (SessionTodo.Info t : todos) {
            if (t == null) continue;
            String s = t.getStatus() != null ? t.getStatus().toLowerCase() : "pending";
            if ("pending".equals(s) || "in_progress".equals(s)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasSuccessfulPlanExit(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) continue;
            if (!"plan_exit".equalsIgnoreCase(part.getTool())) continue;
            ToolState state = part.getState();
            return state != null && state.getStatus() == ToolState.ToolStatus.COMPLETED;
        }
        return false;
    }

    public static boolean isExplicitTodoWriteRequest(String userText) {
        if (userText == null || userText.isBlank()) return false;
        if (!EXPLICIT_TODO_ADD.matcher(userText).find() && !userText.toLowerCase().contains("todo_add")) {
            return false;
        }
        return !parseExplicitTodoContents(userText).isEmpty();
    }

    public static List<String> parseExplicitTodoContents(String userText) {
        List<String> contents = new ArrayList<>();
        if (userText == null || userText.isBlank()) {
            return contents;
        }
        Matcher matcher = QUOTED_CONTENT_ZH.matcher(userText);
        while (matcher.find()) {
            String item = matcher.group(1).strip();
            if (!item.isEmpty()) {
                contents.add(item);
            }
        }
        return contents;
    }

    /** 从 plan_enter 原始诉求中解析待办条目（引号列表或「输出 Ok1, OK2, OK3」）。 */
    public static List<String> parsePlanTodoContentsFromRequest(String userText) {
        List<String> quoted = parseExplicitTodoContents(userText);
        if (!quoted.isEmpty()) {
            return quoted;
        }
        if (userText == null || userText.isBlank()) {
            return List.of();
        }
        Matcher matcher = OUTPUT_TODO_LIST.matcher(userText);
        if (!matcher.find()) {
            return List.of();
        }
        return splitTodoTokens(matcher.group(1));
    }

    static List<String> splitTodoTokens(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String part : raw.split("[,，、\\s]+")) {
            String token = part.strip();
            if (token.isEmpty()) {
                continue;
            }
            String lower = token.toLowerCase();
            if (lower.contains("plan_exit") || lower.contains("plan_enter") || token.contains("然后执行")) {
                continue;
            }
            result.add(token);
        }
        return result;
    }

    public static boolean contentMatches(String expected, String actual) {
        if (expected == null || actual == null) return false;
        String e = expected.strip();
        String a = actual.strip();
        if (e.isEmpty() || a.isEmpty()) return false;
        return e.equals(a) || a.contains(e) || e.contains(a);
    }

    public static boolean todoContentExists(String sessionId, String content) {
        if (sessionId == null || sessionId.isBlank() || content == null || content.isBlank()) {
            return false;
        }
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (SessionTodo.Info todo : todos) {
            if (todo != null && contentMatches(content, todo.getContent())) {
                return true;
            }
        }
        return false;
    }

    static List<String> missingTodoContents(String sessionId, List<String> expected) {
        List<String> missing = new ArrayList<>();
        if (expected == null || expected.isEmpty()) {
            return missing;
        }
        for (String content : expected) {
            if (content == null || content.isBlank()) continue;
            if (!todoContentExists(sessionId, content)) {
                missing.add(content);
            }
        }
        return missing;
    }

    public static boolean needsPlanEnterTodoFallback(String sessionId) {
        if (PlanTransitionStore.peekOriginAgent(sessionId) == null) {
            return false;
        }
        String request = PlanTransitionStore.peekEnterRequest(sessionId);
        if (request == null || request.isBlank()) {
            return false;
        }
        List<String> expected = parsePlanTodoContentsFromRequest(request);
        if (expected.isEmpty()) {
            return false;
        }
        return !missingTodoContents(sessionId, expected).isEmpty();
    }

    /** 用户要求「生成 N 个待办」但未给出具体条目时，解析目标数量。 */
    public static int parseRequestedTodoCount(String userText) {
        if (userText == null || userText.isBlank()) {
            return 0;
        }
        Matcher matcher = TODO_GENERATION_COUNT.matcher(userText);
        if (matcher.find()) {
            return parseCountToken(matcher.group(1));
        }
        matcher = TODO_GENERATION_COUNT_EN.matcher(userText);
        if (matcher.find()) {
            return parseCountToken(matcher.group(1));
        }
        return 0;
    }

    public static boolean isTodoGenerationRequest(String userText) {
        return parseRequestedTodoCount(userText) > 0;
    }

    static int parseCountToken(String token) {
        if (token == null || token.isBlank()) {
            return 0;
        }
        String trimmed = token.strip();
        try {
            int value = Integer.parseInt(trimmed);
            return value > 0 ? value : 0;
        } catch (NumberFormatException ignored) {
            Integer cn = CN_COUNT.get(trimmed);
            if (cn != null) {
                return cn;
            }
            Integer en = EN_COUNT.get(trimmed.toLowerCase());
            return en != null ? en : 0;
        }
    }

    static int countActiveTodos(String sessionId) {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (SessionTodo.Info todo : todos) {
            if (todo == null) {
                continue;
            }
            String status = todo.getStatus() != null ? todo.getStatus().trim().toLowerCase() : "pending";
            if (!"cancelled".equals(status)) {
                count++;
            }
        }
        return count;
    }

    public static boolean needsTodoGenerationFallback(String sessionId, String userText) {
        int requested = parseRequestedTodoCount(userText);
        if (requested <= 0) {
            return false;
        }
        return countActiveTodos(sessionId) < requested;
    }

    /** 手动 Plan：模型未 todo_add 时，按「生成 N 个待办」写入占位 pending 条目。 */
    public static boolean applyTodoGenerationFallback(String sessionId, String userText) {
        if (!needsTodoGenerationFallback(sessionId, userText)) {
            return false;
        }
        int requested = parseRequestedTodoCount(userText);
        int existing = countActiveTodos(sessionId);
        List<SessionTodo.Info> items = new ArrayList<>();
        for (int i = existing + 1; i <= requested; i++) {
            SessionTodo.Info info = new SessionTodo.Info("待办项 " + i);
            info.setStatus("pending");
            info.setPriority("medium");
            info.setSource("plan");
            items.add(info);
        }
        SessionTodo.add(sessionId, items);
        return true;
    }

    /** plan_enter 链：模型未 todo_add 时，按原始诉求直接写入 pending 待办。 */
    public static boolean applyPlanEnterTodoFallback(String sessionId) {
        if (!needsPlanEnterTodoFallback(sessionId)) {
            return false;
        }
        String request = PlanTransitionStore.peekEnterRequest(sessionId);
        List<String> contents = missingTodoContents(sessionId, parsePlanTodoContentsFromRequest(request));
        if (contents.isEmpty()) {
            return false;
        }
        List<SessionTodo.Info> items = new ArrayList<>();
        for (String content : contents) {
            SessionTodo.Info info = new SessionTodo.Info(content);
            info.setStatus("pending");
            info.setPriority("medium");
            info.setSource("plan");
            items.add(info);
        }
        SessionTodo.add(sessionId, items);
        return true;
    }

    public static boolean requestsPlanExit(String userText) {
        return isExplicitPlanExitRequest(userText);
    }

    public static String planExitAfterTodoReminder(String lang, String enterRequest) {
        if (enterRequest != null && requestsPlanExit(enterRequest)) {
            if ("zh".equals(lang)) {
                return "待办已由系统写入。请立即调用 plan_exit 退出规划模式并回到 originAgent，不要继续口头描述执行结果。";
            }
            return "Todos were persisted by the system. Call plan_exit now to leave plan mode and return to originAgent.";
        }
        if ("zh".equals(lang)) {
            return "待办已由系统写入。若规划已完成，请调用 todo_add 确认或继续调整；plan_enter 链路完成后可调用 plan_exit。";
        }
        return "Todos were persisted by the system. Call todo_add to confirm or plan_exit when the plan is ready.";
    }

    /** 用户明确要求 todo_add，但会话中尚未写入足够条目（含模型空口承诺）。 */
    public static boolean needsExplicitTodoWriteFallback(String sessionId, String userText) {
        List<String> expected = parseExplicitTodoContents(userText);
        if (expected.isEmpty()) {
            return false;
        }
        return !missingTodoContents(sessionId, expected).isEmpty();
    }

    /** 本轮 attempted todo_add 但均未成功完成。 */
    public static boolean hasFailedTodoAddAttempts(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        boolean sawTodoAdd = false;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) continue;
            String tool = part.getTool();
            if (tool == null || !tool.toLowerCase().contains("todo_add")) continue;
            sawTodoAdd = true;
            ToolState state = part.getState();
            if (state != null && state.getStatus() == ToolState.ToolStatus.COMPLETED) {
                Object output = state.getOutput();
                if (output != null && output.toString().contains("\"error\"")) continue;
                return false;
            }
        }
        return sawTodoAdd;
    }

    /** 本轮仅有 reasoning/step，无 todo_add 工具也无实质正文交付。 */
    public static boolean isDeliverableMissing(ChatMessage assistantMessage) {
        if (hasSuccessfulTodoWrite(assistantMessage)) return false;
        return longestTextPartLength(assistantMessage) < 20;
    }

    /**
     * 用户已明确给出 todo_add 条目，但模型只输出 reasoning 未调工具时，后端直接写入待办。
     */
    public static boolean applyExplicitTodoWriteFallback(String sessionId, String userText) {
        if (sessionId == null || sessionId.isBlank() || !isExplicitTodoWriteRequest(userText)) {
            return false;
        }
        List<String> expected = parseExplicitTodoContents(userText);
        if (expected.isEmpty()) {
            expected = parsePlanTodoContentsFromRequest(userText);
        }
        List<String> contents = missingTodoContents(sessionId, expected);
        if (contents.isEmpty()) {
            return false;
        }
        List<SessionTodo.Info> items = new ArrayList<>();
        for (String content : contents) {
            SessionTodo.Info info = new SessionTodo.Info(content);
            info.setStatus("pending");
            info.setPriority("medium");
            info.setSource("plan");
            items.add(info);
        }
        SessionTodo.add(sessionId, items);
        return true;
    }

    public static boolean hasSuccessfulTodoWrite(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return false;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) continue;
            String tool = part.getTool();
            if (tool == null || !"todo_add".equalsIgnoreCase(tool)) continue;
            ToolState state = part.getState();
            if (state != null && state.getStatus() == ToolState.ToolStatus.COMPLETED) {
                Object output = state.getOutput();
                if (output != null && output.toString().contains("\"error\"")) continue;
                return true;
            }
        }
        return false;
    }

    /** 模型试图以纯文本结束本轮且尚未 todo_add → 注入提醒继续推理。 */
    public static boolean shouldNudgeForTodoWrite(String sessionId, String agentName, String userText,
                                                  ChatMessage assistantMessage,
                                                  boolean suspended, int nudgeCount) {
        if (!isPlanAgent(agentName) || suspended || nudgeCount >= MAX_TODO_NUDGES_PER_TURN) return false;
        if (isConversationalOnly(userText)) return false;
        if (hasSuccessfulTodoWrite(assistantMessage)) return false;
        if (isRepetitiveTextOutput(assistantMessage)) return false;
        if (sessionId != null && isTodoGenerationRequest(userText)
                && !needsTodoGenerationFallback(sessionId, userText)) {
            return false;
        }
        return true;
    }

    static boolean isRepetitiveTextOutput(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return false;
        List<String> textParts = new ArrayList<>();
        for (MessagePart part : assistantMessage.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT && part.getText() != null) {
                String t = part.getText().strip();
                if (!t.isEmpty()) textParts.add(t);
            }
        }
        if (textParts.size() < 2) return false;
        String last = textParts.get(textParts.size() - 1);
        String prev = textParts.get(textParts.size() - 2);
        return jaccardSimilarity(last, prev) > 0.5;
    }

    static double jaccardSimilarity(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        Set<String> setA = new HashSet<>();
        Set<String> setB = new HashSet<>();
        for (int i = 0; i < a.length() - 1; i++) setA.add(a.substring(i, i + 2));
        for (int i = 0; i < b.length() - 1; i++) setB.add(b.substring(i, i + 2));
        Set<String> intersection = new HashSet<>(setA);
        intersection.retainAll(setB);
        Set<String> union = new HashSet<>(setA);
        union.addAll(setB);
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }

    public static String todoDeliverableReminder(String lang) {
        if ("zh".equals(lang)) {
            return """
                    请用 todo_add 工具输出你的计划。plan 模式下必须以 todo_add 调用收束（至少2条 pending），不要只输出分析文字。
                    - 若已完成澄清/调研，请立即调用 todo_add（至少 2 条 pending）
                    - 禁止以 markdown 长文、调研结论、投资报告等代替 todo_add 收束
                    - 文件写入合并到最后一条待办，不要单独列「生成文件/导出 Markdown」
                    """;
        }
        return """
                Please call todo_add to output your plan. In plan mode you must end with a todo_add call (at least 2 pending items), not just analysis text.
                - If clarification/research is done, call todo_add now (at least 2 pending items)
                - Do not finish with markdown essays, research summaries, or reports instead of todo_add
                - Fold file output into the last content todo item; do not add a separate "generate file" todo
                """;
    }

    public static int longestTextPartLength(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return 0;
        int max = 0;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TEXT) continue;
            String text = part.getText();
            if (text != null) {
                int len = text.strip().length();
                if (len > max) max = len;
            }
        }
        return max;
    }

    /** 全部待办完成但模型没有输出文本内容 → 提醒给出总结。 */
    public static boolean shouldNudgeForFinalReport(ChatMessage assistantMessage, int nudgeCount) {
        if (nudgeCount >= MAX_FINAL_REPORT_NUDGES) return false;
        return longestTextPartLength(assistantMessage) == 0;
    }

    public static String finalReportReminder(String lang) {
        if ("zh".equals(lang)) {
            return """
                    所有待办项已全部完成，但本轮尚未输出任何可交付内容。
                    请简要总结执行结果与关键发现，作为本次任务的收束。
                    """;
        }
        return """
                All todos are completed, but no deliverable content has been output yet.
                Please provide a brief summary of the execution results and key findings.
                """;
    }

    public static int maxFinalReportNudges() {
        return MAX_FINAL_REPORT_NUDGES;
    }

    public static int maxTodoNudgesPerTurn() {
        return MAX_TODO_NUDGES_PER_TURN;
    }

    /** 会话内全部待办是否已完成（cancelled 不计入未完成）。 */
    public static boolean allTodosCompleted(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) return false;
        for (SessionTodo.Info todo : todos) {
            if (todo == null) continue;
            String status = todo.getStatus() != null ? todo.getStatus().trim().toLowerCase() : "pending";
            if ("cancelled".equals(status)) continue;
            if (!"completed".equals(status) && !"complete".equals(status) && !"done".equals(status)) return false;
        }
        return true;
    }
}