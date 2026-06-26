package com.winning.ihs.agentrt.tools.todo;

import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.job.AutomationExecutionSupport;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.*;

/**
 * todo_orchestrate 工具 — LLM 可显式调用来启动/恢复/暂停待办编排器。
 *
 * 用于自然语言意图中的「精确控制」场景：
 * - 「随机完成三个待办并自动执行」→ scope=RANDOM, count=3
 * - 「对现有待办全部执行」→ scope=ALL
 * - 「继续执行」→ action=resume
 *
 * plan 智能体 deny 此工具。
 */
public class TodoOrchestrateTool extends TodoTool {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchestrateTool.class);

    private static final String PROMPT_EN =
            "Start, resume, or pause the todo orchestrator to execute pending tasks.\n\n" +
            "When to call this tool:\n" +
            "- User says 'execute all todos' or 'run all tasks' → action=start, scope=ALL\n" +
            "- User says 'randomly complete 3 todos' → action=start, scope=RANDOM, count=3\n" +
            "- User says 'execute the first 2 todos' → action=start, scope=COUNT, count=2\n" +
            "- User says 'continue execution' → action=resume\n" +
            "- User says 'stop/pause execution' → action=pause\n\n" +
            "Do NOT call this tool:\n" +
            "- When user says 'generate/list todos' (use todo_add instead)\n" +
            "- When user is in plan mode (plan agent should not execute)\n" +
            "- For simple one-step tasks\n\n" +
            "After action=start succeeds, stop this turn immediately. Do not describe todo outcomes or claim items are complete; the orchestrator runs each todo in separate turns.";

    private static final String PROMPT_ZH =
            "启动、恢复或暂停待办编排器以执行 pending 任务。\n\n" +
            "何时调用此工具：\n" +
            "- 用户说「执行所有待办」或「跑所有任务」→ action=start, scope=ALL\n" +
            "- 用户说「随机完成三个待办」→ action=start, scope=RANDOM, count=3\n" +
            "- 用户说「执行前两个待办」→ action=start, scope=COUNT, count=2\n" +
            "- 用户说「继续执行」→ action=resume\n" +
            "- 用户说「停止/暂停执行」→ action=pause\n\n" +
            "不要调用此工具：\n" +
            "- 用户说「生成/列出待办」（用 todo_add）\n" +
            "- 在 plan 模式下（plan 智能体不应执行）\n" +
            "- 简单单步任务\n\n" +
            "action=start 成功后必须立即结束本轮，不要描述各待办执行结果或宣称已完成；编排器会逐条调度执行。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    @Tool(name = "todo_orchestrate", description = "Start, resume, or pause the todo orchestrator to execute pending tasks. Use when user says 'execute all todos', 'randomly complete N todos', 'continue execution', etc.")
    public Map<String, Object> orchestrate(
            @ToolParam(description = "Action: start (begin execution), resume (continue after pause), pause (stop execution)") String action,
            @ToolParam(description = "Scope: ALL (all pending), RANDOM (random N), COUNT (first N), RESUME (from in_progress), IDS (specific ids)", required = false) String scope,
            @ToolParam(description = "Number of todos to execute (for RANDOM or COUNT scope)", required = false) Integer count,
            @ToolParam(description = "Specific todo IDs to execute (for IDS scope)", required = false) String todoIds,
            @ToolParam(description = "Agent to execute with (defaults to current or build)", required = false) String agent
    ) {
        String sessionId = ContextHolder.getSessionID();
        String currentAgent = ContextHolder.getAgentName();
        log.info("=== Tool call: todo_orchestrate === action={} scope={} count={} sessionID={}", action, scope, count, sessionId);

        if (sessionId == null || sessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }
        if (!RequestCtx.isAllowSuspend()) {
            return AutomationExecutionSupport.noInteractError();
        }

        String normalizedAction = action != null ? action.trim().toLowerCase() : "start";

        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sessionId);

        switch (normalizedAction) {
            case "start" -> {
                ExecutionIntent.Trigger trigger = ExecutionIntent.Trigger.TOOL;
                ExecutionIntent.Scope scopeEnum = parseScope(scope);

                // 检查是否有可执行的 pending/in_progress
                List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
                if (todos == null || todos.isEmpty()) {
                    return Map.of("error", "No todos available to execute. Create todos first with todo_add.");
                }

                int pendingCount = 0;
                for (SessionTodo.Info t : todos) {
                    if (t != null && ("pending".equalsIgnoreCase(t.getStatus()) || "in_progress".equalsIgnoreCase(t.getStatus()))) {
                        pendingCount++;
                    }
                }
                if (pendingCount == 0) {
                    return Map.of("error", "All todos are already completed. No pending items to execute.");
                }

                ExecutionIntent.Info intent = new ExecutionIntent.Info();
                intent.setSessionId(sessionId);
                intent.setAutoExecute(true);
                intent.setTrigger(trigger);
                intent.setScope(scopeEnum != null ? scopeEnum : ExecutionIntent.Scope.ALL);
                intent.setCount(count);
                intent.setTodoIds(parseTodoIds(todoIds));
                intent.setAgent(agent != null && !agent.isBlank() ? agent : (currentAgent != null ? currentAgent : "build"));
                intent.setOriginAgent(null);

                boolean started = orchestrator.start(intent);
                if (!started) {
                    TodoOrchState currentState = orchestrator.getState();
                    if (currentState == TodoOrchState.RUNNING) {
                        return orchestratorStartResponse(
                                intent, todos.size(), pendingCount, trigger.name(), true, true);
                    }
                    return Map.of("error", "Failed to start orchestrator (state=" + currentState + ")");
                }

                int runTotal = intent.getScope() == ExecutionIntent.Scope.RANDOM || intent.getScope() == ExecutionIntent.Scope.COUNT
                        ? Math.min(count != null ? count : pendingCount, pendingCount) : pendingCount;
                return orchestratorStartResponse(
                        intent, todos.size(), pendingCount, trigger.name(), true, false, runTotal);
            }
            case "resume" -> {
                boolean resumed = orchestrator.resume();
                if (!resumed) {
                    return Map.of("error", "Cannot resume: orchestrator state=" + orchestrator.getState());
                }
                return Map.of("resumed", true);
            }
            case "pause" -> {
                orchestrator.pause();
                return Map.of("paused", true);
            }
            default -> {
                return Map.of("error", "Invalid action: " + action + ". Valid values: start, resume, pause");
            }
        }
    }

    private ExecutionIntent.Scope parseScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return ExecutionIntent.Scope.ALL;
        }
        try {
            return ExecutionIntent.Scope.valueOf(scope.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ExecutionIntent.Scope.ALL;
        }
    }

    private Map<String, Object> orchestratorStartResponse(ExecutionIntent.Info intent,
                                                          int totalTodos,
                                                          int pendingCount,
                                                          String trigger,
                                                          boolean started,
                                                          boolean alreadyRunning) {
        return orchestratorStartResponse(intent, totalTodos, pendingCount, trigger, started, alreadyRunning, pendingCount);
    }

    private Map<String, Object> orchestratorStartResponse(ExecutionIntent.Info intent,
                                                          int totalTodos,
                                                          int pendingCount,
                                                          String trigger,
                                                          boolean started,
                                                          boolean alreadyRunning,
                                                          int runTotal) {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        boolean zh = "zh".equals(lang);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("started", started);
        response.put("scope", intent.getScope().name());
        response.put("totalTodos", totalTodos);
        response.put("pendingCount", pendingCount);
        response.put("runTotal", runTotal);
        response.put("trigger", trigger);
        if (alreadyRunning) {
            response.put("alreadyRunning", true);
        }
        response.put("__suspend", true);
        response.put("output", zh
                ? "编排器已启动，将逐条执行待办。本轮结束，请勿继续宣称已完成。"
                : "Orchestrator started; todos will run one by one. End this turn and do not claim completion.");
        return response;
    }

    private List<String> parseTodoIds(String todoIds) {
        if (todoIds == null || todoIds.isBlank()) {
            return null;
        }
        // 支持逗号分隔的 id 列表
        String[] parts = todoIds.split(",");
        List<String> ids = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                ids.add(trimmed);
            }
        }
        return ids.isEmpty() ? null : ids;
    }
}
