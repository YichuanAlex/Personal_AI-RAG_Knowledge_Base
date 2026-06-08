package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.List;
import java.util.Map;

/**
    * 待办状态推进工具 — 逐条推进 todo 状态，不允许批量操作
    * 设计原则：工具不给 id 和 status 自由参数，只接受 action：
    * - start: 把第一条 pending 标为 in_progress（开始下一任务）
    * - complete: 把当前 in_progress 标为 completed（完成当前任务）
    * - cancel: 把当前 in_progress 标为 cancelled（取消当前任务）
    * 后端自动决定操作哪条，大模型无法跳步或批量推进
    * 手动触发（编排器）走 PUT /todo/{todoId} API，不受此约束
    * ⚠️ 当前未注册到工具注册中心 — 等待动态注册/过滤策略确定后再启用
 */
public class TodoUpdateTool {

    private static final String PROMPT_EN =
            "Advance through your todo list one step at a time. " +
            "Call 'start' to begin the next task (marks it in_progress), " +
            "then DO the actual work, " +
            "then call 'complete' to mark it done. " +
            "You can only operate on ONE task at a time — no batching. " +
            "Typical flow: start → work → complete → start → work → complete → ...";

    private static final String PROMPT_ZH =
            "逐条推进待办列表。调用 'start' 开始下一任务（标为 in_progress），" +
            "然后做实际工作，完成后再调用 'complete' 标记完成。" +
            "只能逐条操作，不允许批量推进。" +
            "典型流程：start → 工作 → complete → start → 工作 → complete → …";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public TodoUpdateTool() { INSTANCE = this; }
    public static volatile TodoUpdateTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(TodoUpdateTool.class);

    // ⚠️ @Tool 注解已移除 — 暂不注册到工具注册中心
    // 后续动态注册策略确定后重新添加
    public Map<String, Object> todoAdvance(
            String action) {
        String effectiveSessionId = ContextHolder.getSessionID();
        String normalizedAction = normalizeAction(action);
        log.info("=== Tool call: todo_update === action={} sessionID={}", normalizedAction, effectiveSessionId);

        if (effectiveSessionId == null || effectiveSessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }
        if (normalizedAction == null) {
            return Map.of("error", "Invalid action: " + action + ". Valid values: start, complete, cancel");
        }

        List<SessionTodo.Info> todos = SessionTodo.get(effectiveSessionId);
        if (todos == null || todos.isEmpty()) {
            return Map.of("error", "No todos for this session. Use todo_add first.");
        }

        // 查找当前状态的关键条目
        InfoPair pair = findTargetPair(todos);

        switch (normalizedAction) {
            case "start": {
                if (pair.inProgress != null) {
                    return Map.of(
                            "error", "Already has a task in_progress: '" + pair.inProgress.getContent() + "'. Call 'complete' or 'cancel' first.",
                            "currentInProgress", pair.inProgress.getContent()
                    );
                }
                if (pair.firstPending == null) {
                    long done = todos.stream().filter(t -> "completed".equals(t.getStatus()) || "cancelled".equals(t.getStatus())).count();
                    return Map.of("output", "All tasks completed (" + done + "/" + todos.size() + "). No more pending tasks.", "todos", todos);
                }
                SessionTodo.UpdateResult result = SessionTodo.updateStatusById(effectiveSessionId, pair.firstPending.getId(), "in_progress");
                if (!result.isOk()) {
                    return Map.of("error", result.getError());
                }
                todos = SessionTodo.get(effectiveSessionId);
                return Map.of(
                        "title", "Starting: " + pair.firstPending.getContent(),
                        "output", "Marked in_progress: " + pair.firstPending.getContent(),
                        "metadata", Map.of("todos", todos, "currentContent", pair.firstPending.getContent(), "currentStatus", "in_progress")
                );
            }
            case "complete": {
                if (pair.inProgress == null) {
                    return Map.of("error", "No task is in_progress. Call 'start' first to begin a task.");
                }
                SessionTodo.UpdateResult result = SessionTodo.updateStatusById(effectiveSessionId, pair.inProgress.getId(), "completed");
                if (!result.isOk()) {
                    return Map.of("error", result.getError());
                }
                todos = SessionTodo.get(effectiveSessionId);
                long done = todos.stream().filter(t -> "completed".equals(t.getStatus())).count();
                long remaining = todos.size() - done;
                return Map.of(
                        "title", done + "/" + todos.size() + " completed",
                        "output", "Completed: " + pair.inProgress.getContent() + (remaining > 0 ? ". " + remaining + " remaining." : ". All done!"),
                        "metadata", Map.of("todos", todos, "completedContent", pair.inProgress.getContent())
                );
            }
            case "cancel": {
                if (pair.inProgress == null) {
                    return Map.of("error", "No task is in_progress. Call 'start' first to begin a task.");
                }
                SessionTodo.UpdateResult result = SessionTodo.updateStatusById(effectiveSessionId, pair.inProgress.getId(), "cancelled");
                if (!result.isOk()) {
                    return Map.of("error", result.getError());
                }
                todos = SessionTodo.get(effectiveSessionId);
                return Map.of(
                        "title", "Cancelled: " + pair.inProgress.getContent(),
                        "output", "Cancelled: " + pair.inProgress.getContent(),
                        "metadata", Map.of("todos", todos, "cancelledContent", pair.inProgress.getContent())
                );
            }
            default:
                return Map.of("error", "Unknown action: " + normalizedAction);
        }
    }

    /** 找到当前 in_progress 条目和第一条 pending 条目 */
    private InfoPair findTargetPair(List<SessionTodo.Info> todos) {
        SessionTodo.Info inProgress = null;
        SessionTodo.Info firstPending = null;
        for (SessionTodo.Info info : todos) {
            if ("in_progress".equals(info.getStatus()) && inProgress == null) {
                inProgress = info;
            }
            if ("pending".equals(info.getStatus()) && firstPending == null) {
                firstPending = info;
            }
        }
        return new InfoPair(inProgress, firstPending);
    }

    private String normalizeAction(String action) {
        if (action == null) return null;
        String s = action.trim().toLowerCase();
        if ("start".equals(s) || "begin".equals(s)) return "start";
        if ("complete".equals(s) || "done".equals(s) || "finish".equals(s)) return "complete";
        if ("cancel".equals(s) || "skip".equals(s)) return "cancel";
        return null;
    }

    /** 辅助结构：持有 in_progress 和 firstPending 条目 */
    private static class InfoPair {
        final SessionTodo.Info inProgress;
        final SessionTodo.Info firstPending;
        InfoPair(SessionTodo.Info inProgress, SessionTodo.Info firstPending) {
            this.inProgress = inProgress;
            this.firstPending = firstPending;
        }
    }
}
