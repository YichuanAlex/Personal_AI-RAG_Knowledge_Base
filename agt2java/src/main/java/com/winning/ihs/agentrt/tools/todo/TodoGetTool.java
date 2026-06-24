package com.winning.ihs.agentrt.tools.todo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.tool.annotation.Tool;

import java.util.List;
import java.util.Map;

/**
 * 待办读取工具 — 1:1 镜像 TS agent/tools/agent/TodoGetTool.ts。
 *
 * TS 版行为：
 * - 工具 ID: "todo_get"
 * - 参数: 无（从 ctx 取 sessionID）
 * - 返回: title 为 "{N} todos"，output 为 JSON 序列化的 todo 列表
 * - pending 计数: status != "completed" 的项
 */
public class TodoGetTool extends TodoTool {

    private static final String PROMPT_EN =
            "Use this tool to read the current to-do list for the session. " +
            "Use proactively: at start of conversations, before new tasks, " +
            "when uncertain about next steps, after completing tasks. " +
            "Takes no parameters — leave input blank.";

    private static final String PROMPT_ZH =
            "使用此工具读取当前会话的待办列表。主动使用：在对话开始时、新任务之前、" +
            "不确定下一步时、完成任务后。无需参数 — 保持输入为空即可。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    public TodoGetTool() { INSTANCE = this; }
    public static volatile TodoGetTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(TodoGetTool.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Tool(name = "todo_get", description = "Use this tool to read the current to-do list for the session. Use proactively: at start of conversations, before new tasks, when uncertain about next steps, after completing tasks. Takes no parameters — leave input blank.")
    public Map<String, Object> todoGet() {
        String effectiveSessionId = ContextHolder.getSessionID();
        log.info("=== Tool call: todo_get === effectiveSessionId={}", effectiveSessionId);

        if (effectiveSessionId == null || effectiveSessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }

        List<SessionTodo.Info> todos = SessionTodo.get(effectiveSessionId);

        // TS 基线: title 计数过滤掉 completed 状态的 todo
        long pending = todos.stream().filter(t -> !"completed".equals(t.getStatus())).count();

        try {
            // TS 基线: JSON.stringify(todos, null, 2) — pretty print
            String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(todos);
            return Map.of(
                    "title", pending + " todos",
                    "output", json,
                    "metadata", Map.of("todos", todos)
            );
        } catch (Exception e) {
            log.error("todo_get serialize error: {}", e.getMessage());
            return Map.of("title", pending + " todos", "output", "[]", "metadata", Map.of("todos", todos));
        }
    }
}