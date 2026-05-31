package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 待办写入工具 — 仅用于添加待办条目，所有条目默认 pending 状态。
 * 状态推进由前端编排器自动驱动（skill 来源）或用户手动触发（plan 来源），
 * LLM 不再拥有 todo_update 工具，避免随机调用破坏执行顺序。
 */
public class TodoAddTool {

    private static final String PROMPT_EN =
            "Use this tool to add items to a structured task list for your current coding session. " +
            "Helps track progress, organize complex tasks (3+ steps), and demonstrate thoroughness.\n\n" +
            "When to Use:\n" +
            "- Complex multistep tasks (3+ steps)\n" +
            "- Non-trivial tasks requiring planning\n" +
            "- User explicitly requests todo list\n" +
            "- After receiving new instructions\n\n" +
            "When NOT to Use:\n" +
            "- Single straightforward task\n" +
            "- Trivial task\n" +
            "- Purely conversational/informational request\n\n" +
            "All items are created with pending status. " +
            "The frontend orchestrator will auto-execute skill-sourced items; plan-sourced items need user confirmation.";

    private static final String PROMPT_ZH =
            "使用此工具为当前编码会话添加结构化的任务列表项。帮助跟踪进度、组织复杂任务（3步以上）并展示工作严谨性。\n\n" +
            "何时使用：\n" +
            "- 复杂的多步骤任务（3步以上）\n" +
            "- 需要规划的非简单任务\n" +
            "- 用户明确要求待办列表\n" +
            "- 收到新指令后\n\n" +
            "何时不要使用：\n" +
            "- 单一的简单任务\n" +
            "- 微不足道的任务\n" +
            "- 纯对话性/信息性请求\n\n" +
            "所有条目默认创建为 pending 状态。" +
            "skill 来源的待办将由前端编排器自动执行，无需手动确认；plan 来源的待办需用户点击按钮确认执行。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public TodoAddTool() { INSTANCE = this; }
    public static volatile TodoAddTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(TodoAddTool.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Tool(name = "todo_add",
            description = "Add items to a structured task list. Each item has: content (description), priority (high/medium/low). All items are created with pending status. Skill-sourced items auto-execute via the frontend orchestrator; plan-sourced items require user confirmation.")
    public Map<String, Object> todoAdd(
            @ToolParam(description = "Array of todo items. Each item is an object with: content (string, brief task description), priority (string: high/medium/low). Must be an array even for a single item.", required = true)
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

            // 标记来源：plan 智能体产出 → source=plan（需用户确认）；
            // 其他智能体（build/skill 等）产出 → source=skill（自动执行）
            String source = ("plan".equalsIgnoreCase(agentName)) ? "plan" : "skill";
            for (SessionTodo.Info info : parsed) {
                if (info.getSource() == null || info.getSource().isBlank()) {
                    info.setSource(source);
                }
            }

            // 写入 todoStore + 持久化 + SSE 推送
            SessionTodo.update(effectiveSessionId, parsed);

            // TS 基线: title 计数过滤掉 completed 状态
            long pending = parsed.stream().filter(t -> !"completed".equals(t.getStatus())).count();
            String json = objectMapper.writeValueAsString(parsed);

            return Map.of(
                    "title", pending + " todos",
                    "output", json,
                    "metadata", Map.of("todos", parsed, "agent", agentName != null ? agentName : "", "sessionID", effectiveSessionId)
            );
        } catch (Exception e) {
            log.error("todo_add parse error: {}", e.getMessage());
            return Map.of("error", "Failed to parse todos: " + e.getMessage());
        }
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

    /**
     * LLM 偶发输出不完整 JSON（常见为缺失末尾 ] 或 }）。
     * 在不改变既有结构的前提下做最小补齐，避免 todo_add 因轻微格式问题完全失败。
     */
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
}