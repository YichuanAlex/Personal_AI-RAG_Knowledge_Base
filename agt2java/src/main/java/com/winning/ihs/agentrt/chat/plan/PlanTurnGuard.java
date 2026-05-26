package com.winning.ihs.agentrt.chat.plan;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Plan 模式轮次守卫：任务类用户输入必须以 todo_add 待办列表收束，不能用长文报告代替。
 */
public final class PlanTurnGuard {

    private static final int MAX_TODO_NUDGES_PER_TURN = 3;
    private static final int MAX_AUTO_EXECUTE_NUDGES = 3;
    private static final int MAX_FINAL_REPORT_NUDGES = 1;

    /** 寒暄、致谢及身份/能力类元问题——不要求 todo_add，也不应反复 nudge。 */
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

    /** 明显非任务诉求：寒暄、致谢、身份/能力问答等，可不强制待办。 */
    public static boolean isConversationalOnly(String userText) {
        if (userText == null) {
            return true;
        }
        String trimmed = userText.strip();
        if (trimmed.isEmpty()) {
            return false;
        }
        if (trimmed.length() <= 2) {
            return true;
        }
        return NON_TASK_TURN.matcher(trimmed).matches();
    }

    public static boolean hasSuccessfulTodoWrite(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) {
                continue;
            }
            String tool = part.getTool();
            if (tool == null || !"todo_add".equalsIgnoreCase(tool)) {
                continue;
            }
            ToolState state = part.getState();
            if (state != null && state.getStatus() == ToolState.ToolStatus.COMPLETED) {
                Object output = state.getOutput();
                if (output != null && output.toString().contains("\"error\"")) {
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    /**
     * 模型试图以纯文本结束本轮，且尚未成功 todo_add 时，应注入提醒并继续推理。
     * 若最近两次文本输出高度重复（Jaccard 相似度 > 0.5），视为 nudge 无效，不再继续催促。
     */
    public static boolean shouldNudgeForTodoWrite(String agentName, String userText,
                                                  ChatMessage assistantMessage,
                                                  boolean suspended, int nudgeCount) {
        if (!isPlanAgent(agentName) || suspended || nudgeCount >= MAX_TODO_NUDGES_PER_TURN) {
            return false;
        }
        if (isConversationalOnly(userText)) {
            return false;
        }
        if (hasSuccessfulTodoWrite(assistantMessage)) {
            return false;
        }
        if (isRepetitiveTextOutput(assistantMessage)) {
            return false;
        }
        return true;
    }

    /** 最近两个 text part 的 Jaccard 相似度超过阈值时，认为 nudge 无效（LLM 在重复输出相同内容）。 */
    static boolean isRepetitiveTextOutput(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        List<String> textParts = new ArrayList<>();
        for (MessagePart part : assistantMessage.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT && part.getText() != null) {
                String t = part.getText().strip();
                if (!t.isEmpty()) {
                    textParts.add(t);
                }
            }
        }
        if (textParts.size() < 2) {
            return false;
        }
        String last = textParts.get(textParts.size() - 1);
        String prev = textParts.get(textParts.size() - 2);
        return jaccardSimilarity(last, prev) > 0.5;
    }

    /** 简易 Jaccard 相似度：按字符级分词（每2个字符为一个 token），计算交集/并集比。 */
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

    /**
     * 非 Plan 智能体 todo_add 后，是否需要推动自动执行。
     * 限制推动次数，防止 LLM 反复创建待办而不执行。
     */
    public static boolean shouldNudgeForAutoExecute(String agentName, boolean suspended, int nudgeCount) {
        if (isPlanAgent(agentName) || suspended || nudgeCount >= MAX_AUTO_EXECUTE_NUDGES) {
            return false;
        }
        return true;
    }

    /**
     * 检查助手消息是否已包含非 todo_add 的工具调用（表示已开始执行）。
     */
    public static boolean hasStartedExecution(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) {
                continue;
            }
            String tool = part.getTool();
            if (tool != null && !"todo_add".equalsIgnoreCase(tool)) {
                return true;
            }
        }
        return false;
    }

    /** 助手消息中最长 text part 的字符数（用于判断最终报告是否已充分输出）。 */
    public static int longestTextPartLength(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return 0;
        }
        int max = 0;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TEXT) {
                continue;
            }
            String text = part.getText();
            if (text == null) {
                continue;
            }
            int len = text.strip().length();
            if (len > max) {
                max = len;
            }
        }
        return max;
    }

    
    /**
     * 批量执行全部待办完成后，当前轮正文是否仍不足以收束。
     * 只在模型完全没有文本输出时才提醒（纯工具调用、无可交付内容）。
     * 模型自然结束且有任意文本内容 → 不再催促，尊重模型的判断。
     */
    public static boolean shouldNudgeForFinalReport(ChatMessage assistantMessage, int nudgeCount) {
        if (nudgeCount >= MAX_FINAL_REPORT_NUDGES) {
            return false;
        }
        return longestTextPartLength(assistantMessage) == 0;
    }

    public static int maxFinalReportNudges() {
        return MAX_FINAL_REPORT_NUDGES;
    }

    public static int maxTodoNudgesPerTurn() {
        return MAX_TODO_NUDGES_PER_TURN;
    }

    /** 批量执行尚未完成全部待办时，阻止以短摘要 end-turn。 */
    public static String continueBatchExecutionReminder(String lang) {
        if ("zh".equals(lang)) {
            return """
                    批量执行尚未完成：仍有 pending 待办，或最终报告尚未输出。
                    - 继续执行剩余待办；每次 todo_add 只推进一条（pending→in_progress 或 in_progress→completed）
                    - 全部完成后，输出完整可交付报告
                    - 禁止以「报告文件已生成」「核心结论速览」等摘要代替完整报告
                    """;
        }
        return """
                Batch execution is not finished: pending todos remain or the final report has not been delivered.
                Continue executing todos one step per todo_add call, then deliver the full report.
                """;
    }

    /** 全部待办完成但模型没有输出文本内容时，提醒模型给出总结。 */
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

    /** 会话内全部待办是否已完成（cancelled 不计入未完成）。 */
    public static boolean allTodosCompleted(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (SessionTodo.Info todo : todos) {
            if (todo == null) {
                continue;
            }
            String status = todo.getStatus() != null ? todo.getStatus().trim().toLowerCase() : "pending";
            if ("cancelled".equals(status)) {
                continue;
            }
            if (!"completed".equals(status) && !"complete".equals(status) && !"done".equals(status)) {
                return false;
            }
        }
        return true;
    }

    /** 非 Plan 模式：todo_add 后强制自动执行推动语 */
    public static String autoExecuteReminder(String lang) {
        if ("zh".equals(lang)) {
            return """
                    请立即开始执行你刚创建的待办列表，不要只创建不执行。
                    - 从第一条 pending 待办开始执行
                    - 调用 todo_add 将当前项标记为 in_progress；每次 todo_add 只能改一条状态
                    - 完成当前项后再 todo_add 标记 completed，并推进下一条 in_progress
                    - 必须按顺序执行——完成当前项后才能开始下一项，禁止跳步
                    - 直接开始工作，不要询问，不要输出分析报告
                    - 禁止以「已创建待办」「请告诉我」「如需开始」等文案结束
                    """;
        }
        return """
                Immediately start executing the todo list you just created. Do NOT just create todos — execute them.
                - Start with the first pending todo
                - Mark the current item as in_progress via todo_add
                - After completing it, mark as completed via todo_add, then start the next item
                - You MUST execute sequentially — finish current item before starting the next, no skipping
                - Begin working directly, do NOT ask questions, do NOT output analysis
                - Do NOT end with any variation of "todos created" or "let me know"
                """;
    }

    /** 批量执行中：LLM 做了工作但未调 todo_add 更新状态时的提醒 */
    public static String batchExecuteStatusReminder(String lang) {
        if ("zh".equals(lang)) {
            return """
                    你刚完成了一项工作，但没有通过 todo_add 更新待办状态。
                    请立即调用 todo_add 将当前正在执行的待办标记为 completed，
                    然后将下一条 pending 待办标记为 in_progress。
                    必须按顺序推进——只有当前项完成后才能开始下一项，禁止跳步。
                    """;
        }
        return """
                You just completed a task but did not update the todo status via todo_add.
                Immediately call todo_add to mark the current in_progress todo as completed,
                then mark the next pending todo as in_progress.
                You MUST advance sequentially — only start the next item after the current one is completed. No skipping.
                """;
    }
}
