package com.winning.ihs.agentrt.tools.todo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.gurad.PlanTurnGuard;
import com.winning.ihs.agentrt.chat.loop.TodoCreationIntent;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 待办写入工具 — 向当前会话追加待办（逐条或批量），持久化由 {@link SessionTodo#add} 完成。
 */
public class TodoAddTool extends TodoTool {

    private static final String PROMPT_EN =
            "Append tasks to the session todo list. Pass only new items (one or many); existing items are kept.\n" +
            "Use for multistep or non-trivial work, when the user asks for todos, or after new instructions.\n" +
            "Do not use for trivial one-step tasks or casual Q&A.";

    private static final String PROMPT_ZH =
            "向当前会话追加待办。只传新增条目（一条或多条），已有条目保留。\n" +
            "适用于多步骤/非简单任务、用户要求待办、收到新指令后。\n" +
            "不用于简单一步任务或纯闲聊问答。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    public TodoAddTool() { INSTANCE = this; }
    public static volatile TodoAddTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(TodoAddTool.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Tool(name = "todo_add",
            description = "Append new items to the session todo list. Each item: content, priority (high/medium/low). Existing todos are preserved.")
    public Map<String, Object> todoAdd(
            @ToolParam(description = "Array of new todo items to append. Each item: content (string), priority (high/medium/low). Must be an array even for a single item.", required = true)
            Object todos) {
        String effectiveSessionId = ContextHolder.getSessionID();
        String agentName = ContextHolder.getAgentName();
        log.info("=== Tool call: todo_add === effectiveSessionId={}", effectiveSessionId);

        if (effectiveSessionId == null || effectiveSessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }
        if (todos == null) {
            return Map.of("error", "todos is required");
        }

        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(effectiveSessionId);
        if (orchestrator.getState() == TodoOrchState.RUNNING) {
            return Map.of("error", "编排器执行中禁止 todo_add，请通过当前步骤完成待办推进。");
        }

        boolean agentInitiated = false;
        if (!PlanTurnGuard.isPlanAgent(agentName)) {
            String userRequest = resolveLatestRealUserRequest(effectiveSessionId);
            agentInitiated = TodoCreationIntent.isAgentInitiatedTodoCreation(userRequest);
        }

        try {
            List<SessionTodo.Info> parsed = parseTodos(todos);
            String planStatusError = validatePlanTodoStatuses(agentName, effectiveSessionId, parsed);
            if (planStatusError != null) {
                return Map.of("error", planStatusError);
            }
            log.info("todo_add parsed {} todo items", parsed.size());
            if (parsed.isEmpty()) {
                return Map.of("error", "No valid todos provided");
            }

            List<SessionTodo.Info> existing = SessionTodo.get(effectiveSessionId);
            List<SessionTodo.Info> toAdd = new ArrayList<>();
            for (SessionTodo.Info info : parsed) {
                if (isDuplicateContent(existing, info.getContent())) {
                    continue;
                }
                toAdd.add(info);
            }

            List<SessionTodo.Info> all;
            if (toAdd.isEmpty()) {
                all = existing != null ? existing : List.of();
            } else {
                String source = ("plan".equalsIgnoreCase(agentName)) ? "plan" : "skill";
                for (SessionTodo.Info info : toAdd) {
                    if (info.getSource() == null || info.getSource().isBlank()) {
                        info.setSource(source);
                    }
                }
                all = SessionTodo.add(effectiveSessionId, toAdd);
                log.info("todo_add appended {} items ({} duplicates skipped), session total={}",
                        toAdd.size(), parsed.size() - toAdd.size(), all.size());
            }

            // 助手自发创建待办：写入 AGENT_TODO 自动执行意图，由 TurnExtension handoff +
            // OrchestratorAutoStart 在 prompt.complete 后自动推进（不切 plan）。
            if (agentInitiated && PlanTurnGuard.hasPendingTodos(effectiveSessionId)) {
                writeAgentTodoAutoExecuteIntent(effectiveSessionId, agentName);
            }

            return buildSuccessResponse(agentName, effectiveSessionId, all, toAdd.size());
        } catch (Exception e) {
            log.error("todo_add parse error: {}", e.getMessage());
            return Map.of("error", "Failed to parse todos: " + e.getMessage());
        }
    }

    /** 助手自发 todo_add → 写入未消费的 AGENT_TODO 自动执行意图（已有未消费 intent 时不覆盖）。 */
    private void writeAgentTodoAutoExecuteIntent(String sessionId, String agentName) {
        if (ExecutionIntent.getUnconsumedAutoIntent(sessionId) != null) {
            return;
        }
        ExecutionIntent.Info intent = new ExecutionIntent.Info();
        intent.setSessionId(sessionId);
        intent.setAutoExecute(true);
        intent.setTrigger(ExecutionIntent.Trigger.AGENT_TODO);
        intent.setScope(ExecutionIntent.Scope.ALL);
        intent.setAgent(agentName != null && !agentName.isBlank() ? agentName : "build");
        ExecutionIntent.put(intent);
        log.info("todo_add agent-initiated → AGENT_TODO autoExecute intent session={}", sessionId);
    }

    private boolean isDuplicateContent(List<SessionTodo.Info> existing, String content) {
        if (existing == null || existing.isEmpty() || content == null || content.isBlank()) {
            return false;
        }
        for (SessionTodo.Info todo : existing) {
            if (todo != null && PlanTurnGuard.contentMatches(content, todo.getContent())) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> buildSuccessResponse(String agentName, String sessionId,
                                                     List<SessionTodo.Info> all, int appendedCount)
            throws Exception {
        long pending = all.stream().filter(t -> !"completed".equals(t.getStatus())).count();
        String json = objectMapper.writeValueAsString(all);
        return Map.of(
                "title", pending + " todos",
                "output", json,
                "metadata", Map.of(
                        "todos", all,
                        "agent", agentName != null ? agentName : "",
                        "sessionID", sessionId,
                        "appended", appendedCount)
        );
    }

    private List<SessionTodo.Info> parseTodos(Object todosInput) throws Exception {
        List<SessionTodo.Info> result = new ArrayList<>();
        Object node;
        if (todosInput instanceof String raw) {
            String normalized = normalizeTodosString(raw);
            try {
                node = objectMapper.readValue(normalized, Object.class);
            } catch (Exception first) {
                String repaired = tryRepairJsonArrayOrObject(normalized);
                if (repaired.equals(normalized)) {
                    throw first;
                }
                node = objectMapper.readValue(repaired, Object.class);
            }
        } else {
            node = todosInput;
        }

        if (node instanceof Map<?, ?>) {
            node = List.of(node);
        }

        if (node instanceof List<?>) {
            for (Object item : (List<?>) node) {
                if (!(item instanceof Map<?, ?>)) continue;
                result.add(parseTodoItem((Map<?, ?>) item));
            }
        }
        return result;
    }

    private String normalizeTodosString(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private String tryRepairJsonArrayOrObject(String input) {
        if (input == null || input.isBlank()) return input;
        String s = input.trim();
        if (s.startsWith("[") && !s.endsWith("]")) {
            return s + "]";
        }
        if (s.startsWith("{") && !s.endsWith("}")) {
            return s + "}";
        }
        return s;
    }

    private SessionTodo.Info parseTodoItem(Map<?, ?> map) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(map.containsKey("content") ? String.valueOf(map.get("content")) : "");
        info.setStatus(map.containsKey("status") ? String.valueOf(map.get("status")) : "pending");
        info.setPriority(map.containsKey("priority") ? String.valueOf(map.get("priority")) : "medium");
        if (map.containsKey("source") && map.get("source") != null) {
            info.setSource(String.valueOf(map.get("source")));
        }
        return info;
    }

    private String validatePlanTodoStatuses(String agentName, String sessionId, List<SessionTodo.Info> parsed) {
        if (!"plan".equalsIgnoreCase(agentName) || parsed == null || parsed.isEmpty()) {
            return null;
        }
        for (SessionTodo.Info item : parsed) {
            if (item == null) continue;
            String status = item.getStatus() != null ? item.getStatus().trim().toLowerCase() : "pending";
            if ("in_progress".equals(status) || "completed".equals(status) || "complete".equals(status) || "done".equals(status)) {
                return "Plan 模式下 todo_add 仅允许 pending/cancelled 状态。";
            }
        }
        return null;
    }

    /** 取会话中最近一条非 synthetic 的 USER 消息文本。 */
    private static String resolveLatestRealUserRequest(String sessionID) {
        if (sessionID == null || sessionID.isBlank() || "unknown".equals(sessionID)) {
            return null;
        }
        if (MessageService.INSTANCE == null) {
            return null;
        }
        List<ChatMessage> messages = MessageService.INSTANCE.getMessages(sessionID);
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg == null || msg.getInfo() == null
                    || msg.getInfo().getMessageType() != ChatMsgType.USER
                    || msg.getParts() == null) {
                continue;
            }
            boolean synthetic = false;
            StringBuilder text = new StringBuilder();
            for (MessagePart part : msg.getParts()) {
                if (part == null) continue;
                if (Boolean.TRUE.equals(part.getSynthetic())) {
                    synthetic = true;
                    break;
                }
                if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                    if (!text.isEmpty()) text.append('\n');
                    text.append(part.getText().strip());
                }
            }
            if (synthetic) continue;
            String merged = text.toString().strip();
            if (!merged.isEmpty()) {
                return merged;
            }
        }
        return null;
    }
}
