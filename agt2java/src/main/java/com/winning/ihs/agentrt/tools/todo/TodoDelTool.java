package com.winning.ihs.agentrt.tools.todo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 待办删除工具 — 按 id 从当前会话删除待办（逐条或批量），持久化由 {@link SessionTodo#removeByIds} 完成。
 */
public class TodoDelTool extends TodoTool {

    private static final String PROMPT_EN =
            "Remove todos from the session list by id. Call todo_get first if you need ids.\n" +
            "Pass one or many ids. Cannot delete in_progress items (wait for execution to finish or cancel first).";

    private static final String PROMPT_ZH =
            "按 id 从当前会话删除待办。需要 id 时先调用 todo_get。\n" +
            "可传一个或多个 id。不能删除 in_progress 条目（须先完成或取消执行）。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    public TodoDelTool() { INSTANCE = this; }
    public static volatile TodoDelTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(TodoDelTool.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Tool(name = "todo_del",
            description = "Remove session todos by id (one or many). Call todo_get first for ids. in_progress items cannot be deleted.")
    public Map<String, Object> todoDel(
            @ToolParam(description = "Array of todo ids to delete. May be strings or objects with an id field. Must be an array even for a single id.", required = true)
            Object ids) {
        String effectiveSessionId = ContextHolder.getSessionID();
        String agentName = ContextHolder.getAgentName();
        log.info("=== Tool call: todo_del === effectiveSessionId={}", effectiveSessionId);

        if (effectiveSessionId == null || effectiveSessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }
        if (ids == null) {
            return Map.of("error", "ids is required");
        }
        try {
            List<String> parsed = parseIds(ids);
            if (parsed.isEmpty()) {
                return Map.of("error", "No valid ids provided");
            }
            log.info("todo_del parsed {} id(s)", parsed.size());

            SessionTodo.RemoveResult result = SessionTodo.removeByIds(effectiveSessionId, parsed);
            if (!result.getBlockedInProgressIds().isEmpty()) {
                return Map.of(
                        "error",
                        "Cannot delete in_progress todos: " + String.join(", ", result.getBlockedInProgressIds())
                                + ". Complete or cancel execution first."
                );
            }

            List<SessionTodo.Info> remaining = result.getRemaining();
            long pending = remaining.stream().filter(t -> !"completed".equals(t.getStatus())).count();
            String json = objectMapper.writeValueAsString(remaining);

            String output = "Deleted " + result.getDeletedIds().size() + " todo(s)";
            if (!result.getNotFoundIds().isEmpty()) {
                output += "; not found: " + String.join(", ", result.getNotFoundIds());
            }

            return Map.of(
                    "title", pending + " todos",
                    "output", output,
                    "metadata", Map.of(
                            "todos", remaining,
                            "deletedIds", result.getDeletedIds(),
                            "notFoundIds", result.getNotFoundIds(),
                            "agent", agentName != null ? agentName : "",
                            "sessionID", effectiveSessionId
                    )
            );
        } catch (Exception e) {
            log.error("todo_del error: {}", e.getMessage());
            return Map.of("error", "Failed to delete todos: " + e.getMessage());
        }
    }

    private List<String> parseIds(Object idsInput) throws Exception {
        Set<String> ordered = new LinkedHashSet<>();
        Object node;
        if (idsInput instanceof String raw) {
            String normalized = raw == null ? "" : raw.trim();
            try {
                node = objectMapper.readValue(normalized, Object.class);
            } catch (Exception first) {
                String repaired = tryRepairJsonArray(normalized);
                if (repaired.equals(normalized)) {
                    throw first;
                }
                node = objectMapper.readValue(repaired, Object.class);
            }
        } else {
            node = idsInput;
        }

        if (node instanceof String s && !s.isBlank()) {
            ordered.add(s.trim());
            return new ArrayList<>(ordered);
        }
        if (node instanceof Map<?, ?> map) {
            extractIdFromMap(map, ordered);
            return new ArrayList<>(ordered);
        }
        if (node instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String s && !s.isBlank()) {
                    ordered.add(s.trim());
                } else if (item instanceof Map<?, ?> map) {
                    extractIdFromMap(map, ordered);
                }
            }
        }
        return new ArrayList<>(ordered);
    }

    private void extractIdFromMap(Map<?, ?> map, Set<String> out) {
        if (!map.containsKey("id") || map.get("id") == null) return;
        String id = String.valueOf(map.get("id")).trim();
        if (!id.isEmpty()) {
            out.add(id);
        }
    }

    private String tryRepairJsonArray(String input) {
        if (input == null || input.isBlank()) return input;
        String s = input.trim();
        if (s.startsWith("[") && !s.endsWith("]")) {
            return s + "]";
        }
        return s;
    }
}
