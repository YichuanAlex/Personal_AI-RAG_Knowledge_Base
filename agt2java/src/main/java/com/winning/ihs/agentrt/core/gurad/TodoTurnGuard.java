package com.winning.ihs.agentrt.core.gurad;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 待办单条执行轮次守卫：约束 execute_async prompt，并在模型过早宣称「全部完成」时注入纠正。
 * 状态推进主责仍在前端编排器；本类提供 prompt 增强与 end-turn 兜底对齐。
 */
public final class TodoTurnGuard implements AgentGuard {

    private static final int MAX_EXECUTION_NUDGES_PER_TURN = 2;

    private static final Pattern EXECUTION_PROMPT_ZH = Pattern.compile(
            "你现在只执行第\\s*(\\d+)\\s*/\\s*(\\d+)\\s*条待办",
            Pattern.UNICODE_CASE);

    private static final Pattern EXECUTION_PROMPT_EN = Pattern.compile(
            "You are now executing todo step\\s*(\\d+)\\s*/\\s*(\\d+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern CURRENT_TODO = Pattern.compile(
            "当前待办[：:]\\s*(.+)$",
            Pattern.DOTALL | Pattern.UNICODE_CASE);

    private static final Pattern CURRENT_TODO_EN = Pattern.compile(
            "Current todo:\\s*(.+)$",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** 宣称整批/全部待办已完成的表述（单条「第 X/Y 条执行结果」不在此列） */
    private static final Pattern ALL_BATCH_COMPLETE = Pattern.compile(
            "(全部\\s*\\d+\\s*条待办|所有\\s*\\d+\\s*条待办|全部待办|所有待办|三条待办全部|计划全部完成)"
                    + ".*?(已.*完|均已|执行完毕|全部完成)|"
                    + "🎉\\s*全部|"
                    + "all\\s+\\d+\\s+todos?\\s+(are\\s+)?(done|complete(d)?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);

    public static final TodoTurnGuard INSTANCE = new TodoTurnGuard();

    private TodoTurnGuard() {
    }

    @Override
    public String guardId() {
        return "todo-turn";
    }

    public record ExecutionPrompt(int step, int total, String todoContent) {
    }

    public static boolean isTodoExecutionPrompt(String userText) {
        if (userText == null || userText.isBlank()) return false;
        return EXECUTION_PROMPT_ZH.matcher(userText).find()
                || EXECUTION_PROMPT_EN.matcher(userText).find();
    }

    public static ExecutionPrompt parseExecutionPrompt(String userText) {
        if (userText == null || userText.isBlank()) return null;
        Matcher stepMatcher = EXECUTION_PROMPT_ZH.matcher(userText);
        if (!stepMatcher.find()) {
            stepMatcher = EXECUTION_PROMPT_EN.matcher(userText);
            if (!stepMatcher.find()) return null;
        }
        int step = Integer.parseInt(stepMatcher.group(1));
        int total = Integer.parseInt(stepMatcher.group(2));
        String todoContent = "";
        Matcher todoMatcher = CURRENT_TODO.matcher(userText);
        if (todoMatcher.find()) {
            todoContent = todoMatcher.group(1).strip();
        } else {
            todoMatcher = CURRENT_TODO_EN.matcher(userText);
            if (todoMatcher.find()) {
                todoContent = todoMatcher.group(1).strip();
            }
        }
        return new ExecutionPrompt(step, total, todoContent);
    }

    public static String extractAssistantText(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : assistantMessage.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT && part.getText() != null) {
                String t = part.getText().strip();
                if (!t.isEmpty()) {
                    if (!sb.isEmpty()) sb.append('\n');
                    sb.append(t);
                }
            }
        }
        return sb.toString();
    }

    public static boolean claimsAllBatchComplete(String assistantText) {
        if (assistantText == null || assistantText.isBlank()) return false;
        return ALL_BATCH_COMPLETE.matcher(assistantText).find();
    }

    /** 编排器 handoff 轮次中，模型用多条 ✅/已完成 口头宣告多项待办完成。 */
    public static boolean claimsMultipleItemCompletion(String assistantText) {
        if (assistantText == null || assistantText.isBlank()) return false;
        int markers = 0;
        for (int idx = assistantText.indexOf('✅'); idx >= 0; idx = assistantText.indexOf('✅', idx + 1)) {
            markers++;
        }
        int doneCount = 0;
        int searchFrom = 0;
        while (true) {
            int idx = assistantText.indexOf("已完成", searchFrom);
            if (idx < 0) break;
            doneCount++;
            searchFrom = idx + 3;
        }
        return markers >= 2 || doneCount >= 2;
    }

    public static boolean hasSuccessfulOrchestratorStart(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return false;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) continue;
            if (!"todo_orchestrate".equalsIgnoreCase(part.getTool())) continue;
            ToolState state = part.getState();
            if (state == null || state.getStatus() != ToolState.ToolStatus.COMPLETED) continue;
            Object output = state.getOutput();
            if (output == null) continue;
            String text = output.toString();
            if (text.contains("\"error\"")) continue;
            if (text.contains("\"started\":true") || text.contains("started=true")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 非单条执行 prompt 的 handoff 轮次：编排器已接手或即将接手，但模型仍口头宣称多项/全部完成。
     */
    public static boolean shouldTrimPostHandoffHallucination(String sessionId,
                                                             String userText,
                                                             ChatMessage assistantMessage) {
        if (isTodoExecutionPrompt(userText)) return false;
        if (!hasSuccessfulOrchestratorStart(assistantMessage)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)) {
            return false;
        }
        if (PlanTurnGuard.allTodosCompleted(sessionId)) return false;
        String assistantText = extractAssistantText(assistantMessage);
        return claimsAllBatchComplete(assistantText) || claimsMultipleItemCompletion(assistantText);
    }

    /** 移除 handoff 工具之后的口头完成宣告，保留 handoff 前的说明文本。 */
    public static void trimPostHandoffHallucinatedText(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) return;
        int handoffIndex = -1;
        List<MessagePart> parts = assistantMessage.getParts();
        for (int i = 0; i < parts.size(); i++) {
            MessagePart part = parts.get(i);
            if (part == null || part.getType() != MsgPartType.TOOL) continue;
            String tool = part.getTool();
            if ("todo_orchestrate".equalsIgnoreCase(tool) || "todo_add".equalsIgnoreCase(tool)) {
                handoffIndex = i;
            }
        }
        if (handoffIndex < 0) return;

        List<MessagePart> kept = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            MessagePart part = parts.get(i);
            if (part == null) continue;
            if (i <= handoffIndex) {
                kept.add(part);
                continue;
            }
            if (part.getType() != MsgPartType.TEXT) {
                kept.add(part);
                continue;
            }
            String text = part.getText() != null ? part.getText() : "";
            if (!claimsAllBatchComplete(text) && !claimsMultipleItemCompletion(text)) {
                kept.add(part);
            }
        }
        parts.clear();
        parts.addAll(kept);
    }

    /**
     * 模型在单条执行轮次中宣称「全部/整批完成」，但会话待办尚未全部 completed，或当前并非最后一步。
     */
    public static boolean shouldNudgeForPrematureBatchCompletion(String sessionId,
                                                                 String userText,
                                                                 ChatMessage assistantMessage,
                                                                 boolean suspended,
                                                                 int nudgeCount) {
        if (suspended || nudgeCount >= MAX_EXECUTION_NUDGES_PER_TURN) return false;
        if (!isTodoExecutionPrompt(userText)) return false;
        ExecutionPrompt parsed = parseExecutionPrompt(userText);
        if (parsed == null) return false;
        String assistantText = extractAssistantText(assistantMessage);
        if (!claimsAllBatchComplete(assistantText)) return false;
        if (parsed.step() < parsed.total()) return true;
        return !PlanTurnGuard.allTodosCompleted(sessionId);
    }

    public static String prematureBatchCompletionReminder(String lang, ExecutionPrompt parsed) {
        if (AgentRTProp.INSTANCE.isZh() || "zh".equals(lang)) {
            return """
                    你正在单条待办执行模式（第 %d/%d 条），禁止宣称「全部待办已完成」或「计划全部完成」。
                    - 本轮只汇报当前待办的执行结果与关键发现
                    - 不要替其他待办做完成声明；其余条目由系统编排器推进
                    - 若当前待办尚未通过工具完成实质工作，请继续执行而非输出完成结论
                    """.formatted(parsed.step(), parsed.total());
        }
        return """
                You are in single-todo execution mode (step %d/%d). Do not claim that all todos or the full plan is complete.
                - Report only this todo's outcome
                - Do not declare other todos done; the orchestrator advances them
                - If substantive work is unfinished, keep executing instead of concluding
                """.formatted(parsed.step(), parsed.total());
    }

    public static int maxExecutionNudgesPerTurn() {
        return MAX_EXECUTION_NUDGES_PER_TURN;
    }

    /** 为 execute_async 注入待办快照与更严格的执行约束（幂等：已含快照则跳过）。 */
    public static String enrichExecutionPrompt(String sessionId, String content) {
        if (content == null || content.isBlank()) return content;
        if (content.contains("【待办队列状态") || content.contains("[Todo queue snapshot")) return content;

        ExecutionPrompt parsed = parseExecutionPrompt(content);
        boolean zh = AgentRTProp.INSTANCE.isZh();
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        StringBuilder sb = new StringBuilder(content.strip());
        sb.append("\n\n");
        sb.append(buildTodoStatusSnapshot(todos, parsed, zh));
        sb.append("\n");
        sb.append(buildExecutionConstraints(parsed, zh));
        return sb.toString();
    }

    static String buildTodoStatusSnapshot(List<SessionTodo.Info> todos, ExecutionPrompt parsed, boolean zh) {
        String header = zh
                ? "【待办队列状态（系统快照，勿自行推断已完成项）】"
                : "[Todo queue snapshot (system state — do not infer completed items yourself)]";
        StringBuilder sb = new StringBuilder(header).append('\n');
        if (todos == null || todos.isEmpty()) {
            sb.append(zh ? "（无待办）" : "(no todos)");
            return sb.toString();
        }
        for (int i = 0; i < todos.size(); i++) {
            SessionTodo.Info todo = todos.get(i);
            if (todo == null) continue;
            String status = todo.getStatus() != null ? todo.getStatus() : "pending";
            String marker = parsed != null && parsed.step() == i + 1
                    ? (zh ? " ← 本轮执行" : " ← this turn")
                    : "";
            sb.append(i + 1).append(". [").append(status).append("] ")
                    .append(todo.getContent() != null ? todo.getContent().strip() : "")
                    .append(marker).append('\n');
        }
        return sb.toString().strip();
    }

    static String buildExecutionConstraints(ExecutionPrompt parsed, boolean zh) {
        if (zh) {
            String stepHint = parsed != null
                    ? "第 " + parsed.step() + "/" + parsed.total() + " 条"
                    : "当前";
            return """
                    严格约束（系统追加）：
                    3) 禁止宣称「全部待办已完成」「计划全部完成」或替其他条目做完成声明，除非上述快照中每一项均为 completed。
                    4) 本轮只汇报%s的执行结果；待办状态由系统编排器更新，你不得自行标记 completed。
                    5) 若当前待办需要读文件/搜索/写文件等工具，必须先实际调用工具再给出完成结论；禁止仅凭历史上下文臆断已完成。
                    """.formatted(stepHint);
        }
        String stepHint = parsed != null
                ? "step " + parsed.step() + "/" + parsed.total()
                : "the current";
        return """
                Strict constraints (system appended):
                3) Do not claim all todos or the full plan is complete unless every item in the snapshot above is completed.
                4) Report only %s todo outcome this turn; the orchestrator updates statuses — do not mark completed yourself.
                5) If tools are needed (read/search/write/API), call them before claiming completion; do not infer done from prior context.
                """.formatted(stepHint);
    }

    /**
     * end-turn 兜底：将内容与 prompt 匹配的 in_progress 待办标为 completed。
     * 前端编排器仍是主路径；此处仅在单 in_progress 且内容匹配时补写，避免文案与状态脱节。
     */
    public static SessionTodo.UpdateResult tryCompleteMatchingInProgressTodo(String sessionId,
                                                                           String expectedContent) {
        if (sessionId == null || sessionId.isBlank()) {
            return SessionTodo.UpdateResult.error("sessionId required");
        }
        if (expectedContent == null || expectedContent.isBlank()) {
            return SessionTodo.UpdateResult.error("expectedContent required");
        }
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return SessionTodo.UpdateResult.error("no todos");
        }

        SessionTodo.Info inProgress = null;
        for (SessionTodo.Info todo : todos) {
            if (todo == null) continue;
            if ("in_progress".equalsIgnoreCase(todo.getStatus())) {
                if (inProgress != null) {
                    return SessionTodo.UpdateResult.error("multiple in_progress todos");
                }
                inProgress = todo;
            }
        }
        if (inProgress == null) {
            return SessionTodo.UpdateResult.error("no in_progress todo");
        }
        if (!contentMatches(expectedContent, inProgress.getContent())) {
            return SessionTodo.UpdateResult.error("in_progress content mismatch");
        }
        return SessionTodo.updateStatusById(sessionId, inProgress.getId(), "completed");
    }

    static boolean contentMatches(String expected, String actual) {
        return PlanTurnGuard.contentMatches(expected, actual);
    }

    /** 单条执行轮次是否以可推进的终态结束（与前端 isAssistantTurnComplete 对齐） */
    public static boolean isSuccessfulExecutionFinish(String finish, boolean suspended) {
        if (suspended || finish == null || finish.isBlank()) return false;
        return !"tool-calls".equals(finish) && !"unknown".equals(finish)
                && !"aborted".equals(finish) && !"error".equals(finish);
    }
}
