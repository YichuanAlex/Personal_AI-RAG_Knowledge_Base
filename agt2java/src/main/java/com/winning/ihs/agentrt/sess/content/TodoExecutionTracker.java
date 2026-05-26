package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.chat.plan.PlanTurnGuard;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 批量执行期间由后端推进待办状态，不依赖前端 override 或 LLM 是否记得调 todo_add。
 * 每次变更经 SessionTodo.updateStatus → Bus → SSE → DB/磁盘。
 */
public final class TodoExecutionTracker {

    private static final Logger log = LoggerFactory.getLogger(TodoExecutionTracker.class);

    private TodoExecutionTracker() {
    }

    /** 用户点「全部执行」：将第一条 pending 标为 in_progress 并推送 SSE。 */
    public static void onBatchExecuteStart(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        int idx = firstIndexWithStatus(todos, "pending");
        if (idx < 0) {
            log.info("onBatchExecuteStart: no pending todo for session {}", sessionId);
            return;
        }
        log.info("onBatchExecuteStart: session {} mark index {} in_progress", sessionId, idx);
        SessionTodo.updateStatus(sessionId, idx, "in_progress");
    }

    /**
     * 助手一轮 tool-calls 结束后：检查是否需要注入 todo_add 状态更新提醒。
     *
     * 不再自动推进——旧逻辑盲标 in_progress→completed，不校验工作是否对应当前待办，
     * 导致 LLM 跳步时仍把被跳过的待办标为 completed。
     *
     * @return true 表示 LLM 做了实质工作但没调 todo_add，需要注入 nudge 提醒
     */
    public static boolean onAssistantToolIteration(String sessionId, ChatMessage assistantMessage) {
        if (sessionId == null || sessionId.isBlank() || !SessionTodo.isExecutingTodos(sessionId)) {
            return false;
        }
        if (PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)) {
            return false;
        }
        if (!hasCompletedWorkTool(assistantMessage)) {
            return false;
        }
        log.info("onAssistantToolIteration: session {} — work done without todo_add, nudge needed", sessionId);
        return true;
    }

    /** 会话 idle 时收束：将剩余 pending/in_progress 标为 completed（用户已触发全部执行）。 */
    public static void finalizeOnSessionIdle(String sessionId) {
        if (sessionId == null || sessionId.isBlank() || !SessionTodo.isExecutingTodos(sessionId)) {
            return;
        }
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos.isEmpty()) {
            return;
        }
        boolean any = false;
        for (int i = 0; i < todos.size(); i++) {
            String status = normalizeStatus(todos.get(i).getStatus());
            if ("pending".equals(status) || "in_progress".equals(status)) {
                SessionTodo.updateStatus(sessionId, i, "completed");
                any = true;
            }
        }
        if (any) {
            log.info("finalizeOnSessionIdle: completed remaining todos for session {}", sessionId);
        }
    }

    
    private static boolean hasCompletedWorkTool(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL) {
                continue;
            }
            String tool = part.getTool();
            if (tool == null
                    || "todo_add".equalsIgnoreCase(tool)
                    || "todo_get".equalsIgnoreCase(tool)) {
                continue;
            }
            ToolState state = part.getState();
            if (state == null || state.getStatus() != ToolState.ToolStatus.COMPLETED) {
                continue;
            }
            Object output = state.getOutput();
            if (output != null && output.toString().contains("\"error\"")) {
                continue;
            }
            return true;
        }
        return false;
    }

    private static int firstIndexWithStatus(List<SessionTodo.Info> todos, String target) {
        if (todos == null || todos.isEmpty()) {
            return -1;
        }
        String normalizedTarget = normalizeStatus(target);
        for (int i = 0; i < todos.size(); i++) {
            SessionTodo.Info todo = todos.get(i);
            if (todo == null) {
                continue;
            }
            if (normalizedTarget.equals(normalizeStatus(todo.getStatus()))) {
                return i;
            }
        }
        return -1;
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "pending";
        }
        String s = status.trim().toLowerCase();
        if ("complete".equals(s) || "done".equals(s)) {
            return "completed";
        }
        return s;
    }
}
