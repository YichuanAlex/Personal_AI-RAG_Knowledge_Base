package com.winning.ihs.agentrt.tools.base;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.tools.shell.BashTool;
import com.winning.ihs.agentrt.chat.loop.LoopSubtask;
import com.winning.ihs.agentrt.chat.loop.SessionHierarchy;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Task tool — mirrors TS agent/tools/agent/TaskTool.ts 1:1.
 *
 * Creates a subtask for an agent to handle independently.
 * Subtasks run in child sessions with their own message context.
 *
 * TS TaskTool:
 * - description: short task title
 * - prompt: detailed instructions for the sub-agent
 * - subagent_type: which agent template to use
 * - session_id: optional existing task session to continue
 */
public class TaskTool extends OtherTool {
    private static final Pattern COMMAND_PREFIX = Pattern.compile("(?i)^(?:execute|run|执行)\\s+(.+)$");

    private static final String PROMPT_EN =
            "Launch a new agent to handle complex, multistep tasks autonomously.\n\n" +
            "Available agent types and the tools they have access to vary by configuration.\n\n" +
            "When using the Task tool, you must specify a subagent_type parameter to select which agent type to use.\n\n" +
            "When to use the Task tool:\n" +
            "- When you are instructed to execute custom slash commands\n\n" +
            "When NOT to use the Task tool:\n" +
            "- If you want to read a specific file path, use the Read or Glob tool instead\n" +
            "- If you are searching for a specific class definition, use the Glob tool instead\n" +
            "- If you are searching for code within specific files, use the Read tool instead\n\n" +
            "Usage notes:\n" +
            "1. Launch multiple agents concurrently whenever possible\n" +
            "2. Each agent invocation is stateless unless you provide a session_id\n" +
            "3. Clearly tell the agent whether you expect it to write code or just to do research";

    private static final String PROMPT_ZH =
            "启动一个新的智能体来自主处理复杂的多步骤任务。\n\n" +
            "可用的智能体类型及其可访问的工具因配置而异。\n\n" +
            "使用 Task 工具时，必须指定 subagent_type 参数来选择智能体类型。\n\n" +
            "何时使用 Task 工具：\n" +
            "- 当你需要执行自定义斜杠命令时\n\n" +
            "何时不要使用 Task 工具：\n" +
            "- 如果你想读取特定的文件路径，请使用 Read 或 Glob 工具\n" +
            "- 如果你想搜索特定的类定义，请使用 Glob 工具\n" +
            "- 如果你想在特定文件中搜索代码，请使用 Read 工具\n\n" +
            "使用说明：\n" +
            "1. 尽可能同时启动多个智能体\n" +
            "2. 每次智能体调用是无状态的，除非你提供 session_id\n" +
            "3. 明确告诉智能体你期望它编写代码还是仅做研究";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public BatchEligibility batchEligibility() {
        return BatchEligibility.DENY;
    }


    public TaskTool() { INSTANCE = this; }
    public static volatile TaskTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(TaskTool.class);
    private static final String EXECUTION_MODE_SERIAL = "serial";
    private static final String EXECUTION_MODE_PARALLEL = "parallel";
    private static final int MAX_BACKGROUND_TASKS = 4;
    @FunctionalInterface
    public interface SubtaskRunner {
        void run(RunSubtaskInput input) throws Exception;
    }
    private static volatile SubtaskRunner subtaskRunner = LoopSubtask::runSubtask;
    private static final ExecutorService BACKGROUND_EXECUTOR = Executors.newFixedThreadPool(MAX_BACKGROUND_TASKS, r -> {
        Thread t = new Thread(r, "tasktool-bg");
        t.setDaemon(true);
        return t;
    });

    public static final String TOOL_ID = "task";

    /** 内存中的任务存储 — 任务 ID 到任务状态的映射 */
    private final Map<String, TaskInfo> taskStore = new ConcurrentHashMap<>();
    @Tool(name = "task", description = "Create a subtask for an agent to handle. The sub-agent works independently and returns results.")
    public Map<String, Object> task(
            @ToolParam(description = "A short (3-5 words) description of the task") String description,
            @ToolParam(description = "The detailed task for the sub-agent to perform") String prompt,
            @ToolParam(description = "The type of specialized agent to use") String subagentType,
            @ToolParam(description = "Existing task session ID to continue") String sessionId,
            @ToolParam(description = "Execution strategy: serial or parallel") String executionMode,
            @ToolParam(description = "Parallel group id for concurrent task calls") String parallelGroupId,
            @ToolParam(description = "Run task in background without blocking current turn") Boolean runInBackground) {
        log.info("=== Tool call: task === description={}, agent={}", description, subagentType);

        try {
            String normalizedExecutionMode = normalizeExecutionMode(executionMode);
            boolean shouldRunInBackground = shouldRunInBackground(normalizedExecutionMode, runInBackground);
            // Create or continue a task session — mirrors TS TaskTool subtask creation
            String taskId;
            TaskInfo existing = null;
            if (sessionId != null && !sessionId.isEmpty()) {
                existing = taskStore.get(sessionId);
            }
            if (existing != null) {
                // Continue existing task
                taskId = sessionId;
                existing.setStatus("running");
                log.info("Continuing task: {}", taskId);
            } else {
                if (sessionId != null && !sessionId.isEmpty()) {
                    // session_id 只用于续跑；不存在时降级为新任务，避免一次错误参数导致 task 直接失败。
                    log.warn("Task session not found: {}, creating a new task instead", sessionId);
                }
                // Create new task — mirrors TS creating child session with parentID
                taskId = "task_" + System.nanoTime();
                TaskInfo info = new TaskInfo();
                info.setId(taskId);
                info.setDescription(description);
                info.setSubagentType(subagentType);
                info.setStatus("created");
                info.setCreatedAt(System.currentTimeMillis());
                taskStore.put(taskId, info);
                log.info("Task created: {} with agent {}", taskId, subagentType);
            }

            // bash 子代理走 BashTool 快速路径
            if (isBashSubagent(subagentType)) {
                String command = resolveCommandFromPrompt(prompt);
                if (command == null || command.isBlank()) {
                    return Map.of("taskId", taskId, "description", description,
                            "status", "error", "subagentType", subagentType,
                            "error", "Empty bash command");
                }
                Map<String, Object> shellResult = new BashTool().execute(command, 30, null);
                int exitCode = (shellResult.get("exitCode") instanceof Number n) ? n.intValue() : -1;
                TaskInfo taskInfo = taskStore.get(taskId);
                if (taskInfo != null) {
                    taskInfo.setStatus(exitCode == 0 ? "completed" : "failed");
                    taskInfo.setResult(shellResult.toString());
                }
                return Map.of("taskId", taskId, "description", description,
                        "status", exitCode == 0 ? "completed" : "failed",
                        "subagentType", subagentType, "result", shellResult);
            }

            // === 真正调用 LoopSubtask 执行子任务 ===
            String parentSessionId = ContextHolder.getSessionID();
            String modelId = ContextHolder.getModelID();

            if (parentSessionId != null && !parentSessionId.isEmpty()) {
                String boundGroup = GroupSessionBinder.getBoundGroup(parentSessionId);
                if (boundGroup != null) {
                    GroupDiscussionController gdc = GroupDiscussionController.forSession(parentSessionId);
                    if (gdc.getPhase() == GroupDiscussionController.Phase.DISCUSS) {
                        return Map.of(
                                "taskId", taskId,
                                "description", description != null ? description : "",
                                "status", "error",
                                "subagentType", subagentType != null ? subagentType : "",
                                "error", AgentRTProp.INSTANCE.isZh()
                                        ? "讨论阶段禁止 task：请用 relay_queue 设队并正常发言；执行阶段再 task 派活"
                                        : "task is blocked in DISCUSS phase; use relay_queue + normal text, then task in EXECUTE");
                    }
                }
            }

            if (parentSessionId == null || parentSessionId.isEmpty()) {
                log.warn("TaskTool: no parent session ID in ContextHolder, falling back to event-only");
                GlobalBus.INSTANCE.broadcast("task.created", Map.of(
                        "taskId", taskId, "description", description,
                        "subagentType", subagentType, "prompt", prompt));
                Map<String, Object> metadata = new java.util.LinkedHashMap<>();
                metadata.put("executionMode", normalizedExecutionMode);
                metadata.put("parallelGroupId", parallelGroupId == null ? "" : parallelGroupId);
                metadata.put("runInBackground", shouldRunInBackground);
                metadata.put("subagentType", resolveSubagentType(subagentType));
                return Map.of("taskId", taskId, "description", description,
                        "status", existing != null ? "running" : "created",
                        "subagentType", subagentType,
                        "result", "Task created and waiting for parent session context",
                        "metadata", metadata);
            }

            // 预生成子会话 ID — TaskTool 和 LoopSubtask 共用同一个，确保前端 metadata.sessionId 一致
            String childSessionId = "task_" + System.nanoTime() + "_child";
            TaskInfo tracked = taskStore.get(taskId);
            if (tracked != null) {
                tracked.setChildSessionId(childSessionId);
            }

            int depth = SessionHierarchy.INSTANCE.getDepth(parentSessionId);
            log.info("Delegating task to sub-agent: type={}, parentSession={}, depth={}, childSession={}",
                    subagentType, parentSessionId, depth, childSessionId);

            RunSubtaskInput input = new RunSubtaskInput(parentSessionId);
            input.modelID = modelId != null ? modelId : "glm-5.1";
            input.depth = depth;
            input.childSessionId = childSessionId;
            input.managedByToolCall = true;

            // 构造 task MessagePart — LoopSubtask 读取 task.getTool() 作为 agent 名称
            MessagePart taskPart = MessagePart.builder()
                    .type(MsgPartType.TOOL)
                    .tool(subagentType != null ? subagentType : "general")
                    .text(prompt)
                    .metadata(description != null ? Map.of("description", description) : Map.of())
                    .build();
            input.task = taskPart;

            if (shouldRunInBackground) {
                TaskInfo taskInfo = taskStore.get(taskId);
                if (taskInfo != null) {
                    taskInfo.setStatus("running");
                }
                GlobalBus.INSTANCE.broadcast("task.updated", Map.of(
                        "taskId", taskId,
                        "sessionId", childSessionId,
                        "status", "running",
                        "executionMode", normalizedExecutionMode,
                        "parallelGroupId", parallelGroupId == null ? "" : parallelGroupId
                ));
                final String bgTaskId = taskId;
                final String bgDescription = description;
                final String bgSubagentType = subagentType;
                final String bgParallelGroupId = parallelGroupId;
                final String bgExecutionMode = normalizedExecutionMode;
                BACKGROUND_EXECUTOR.submit(() -> executeSubtask(bgTaskId, childSessionId, bgDescription, bgSubagentType, input, bgExecutionMode, bgParallelGroupId));
                Map<String, Object> metadata = new java.util.LinkedHashMap<>();
                metadata.put("sessionId", childSessionId);
                metadata.put("summary", List.of());
                metadata.put("finalText", "");
                metadata.put("executionMode", normalizedExecutionMode);
                metadata.put("parallelGroupId", parallelGroupId == null ? "" : parallelGroupId);
                metadata.put("runInBackground", true);
                metadata.put("subagentType", resolveSubagentType(subagentType));
                return Map.of("taskId", taskId, "description", description,
                        "status", "running", "subagentType", subagentType,
                        "result", "Subtask is running in background",
                        "metadata", metadata);
            }

            return executeSubtask(taskId, childSessionId, description, subagentType, input, normalizedExecutionMode, parallelGroupId);
        } catch (Exception e) {
            log.error("task error: {}", e.getMessage());
            return Map.of("error", "Failed to create task: " + e.getMessage());
        }
    }

    private Map<String, Object> executeSubtask(String taskId, String childSessionId, String description, String subagentType,
                                               RunSubtaskInput input, String executionMode, String parallelGroupId) {
        try {
            subtaskRunner.run(input);
            TaskInfo taskInfo = taskStore.get(taskId);
            String finalText = collectChildFinalText(childSessionId);
            if (taskInfo != null) {
                taskInfo.setStatus("completed");
                taskInfo.setResult(finalText);
            }
            List<Map<String, Object>> summary = collectChildToolSummary(childSessionId);
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("sessionId", childSessionId);
            metadata.put("summary", summary);
            metadata.put("finalText", finalText);
            metadata.put("executionMode", executionMode);
            metadata.put("parallelGroupId", parallelGroupId == null ? "" : parallelGroupId);
            metadata.put("runInBackground", false);
            metadata.put("subagentType", resolveSubagentType(subagentType));
            GlobalBus.INSTANCE.broadcast("task.updated", Map.of(
                    "taskId", taskId,
                    "sessionId", childSessionId,
                    "status", "completed",
                    "finalText", finalText,
                    "executionMode", executionMode,
                    "parallelGroupId", parallelGroupId == null ? "" : parallelGroupId
            ));
            return Map.of("taskId", taskId, "description", description,
                    "status", "completed", "subagentType", subagentType,
                    "result", finalText,
                    "metadata", metadata);
        } catch (Exception e) {
            log.error("Subtask delegation failed: {}", e.getMessage(), e);
            TaskInfo taskInfo = taskStore.get(taskId);
            if (taskInfo != null) {
                taskInfo.setStatus("failed");
            }
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("sessionId", childSessionId);
            metadata.put("executionMode", executionMode);
            metadata.put("parallelGroupId", parallelGroupId == null ? "" : parallelGroupId);
            metadata.put("runInBackground", false);
            metadata.put("subagentType", resolveSubagentType(subagentType));
            GlobalBus.INSTANCE.broadcast("task.updated", Map.of(
                    "taskId", taskId,
                    "sessionId", childSessionId,
                    "status", "failed",
                    "error", e.getMessage(),
                    "executionMode", executionMode,
                    "parallelGroupId", parallelGroupId == null ? "" : parallelGroupId
            ));
            return Map.of("taskId", taskId, "description", description,
                    "status", "error", "subagentType", subagentType,
                    "error", e.getMessage(),
                    "metadata", metadata);
        }
    }

    private String normalizeExecutionMode(String executionMode) {
        if (executionMode == null || executionMode.isBlank()) return EXECUTION_MODE_SERIAL;
        String normalized = executionMode.trim().toLowerCase();
        if (EXECUTION_MODE_PARALLEL.equals(normalized)) return EXECUTION_MODE_PARALLEL;
        return EXECUTION_MODE_SERIAL;
    }

    private boolean shouldRunInBackground(String executionMode, Boolean runInBackground) {
        if (Boolean.TRUE.equals(runInBackground)) return true;
        return EXECUTION_MODE_PARALLEL.equals(executionMode);
    }

    public static void setSubtaskRunnerForTest(SubtaskRunner runner) {
        subtaskRunner = runner == null ? LoopSubtask::runSubtask : runner;
    }

    public static void resetSubtaskRunnerForTest() {
        subtaskRunner = LoopSubtask::runSubtask;
    }

    /**
     * 并行 task 汇总完成时构建 metadata（供 ToolCallExecutor 写入 completed part）。
     */
    public static Map<String, Object> completionMetadataForChild(String childSessionId, String finalText) {
        return completionMetadataForChild(childSessionId, finalText, null);
    }

    public static Map<String, Object> completionMetadataForChild(String childSessionId, String finalText,
                                                                   String subagentType) {
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("sessionId", childSessionId);
        metadata.put("finalText", finalText != null ? finalText : "");
        metadata.put("summary", INSTANCE != null ? INSTANCE.collectChildToolSummary(childSessionId) : List.of());
        metadata.put("runInBackground", true);
        metadata.put("subagentType", resolveSubagentType(subagentType));
        return metadata;
    }

    private static String resolveSubagentType(String subagentType) {
        if (subagentType == null || subagentType.isBlank()) return "general";
        return subagentType.trim();
    }

    public static TaskInfo awaitTaskCompletion(String taskId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(timeoutMs, 1000);
        while (System.currentTimeMillis() < deadline) {
            TaskTool tool = INSTANCE;
            if (tool == null) return null;
            TaskInfo info = tool.getTask(taskId);
            if (info != null && ("completed".equals(info.getStatus()) || "failed".equals(info.getStatus()))) {
                return info;
            }
            try {
                Thread.sleep(80);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    /**
     * Get task info by ID.
     */
    public TaskInfo getTask(String taskId) {
        return taskStore.get(taskId);
    }

    /**
     * Update task status.
     */
    public void updateTaskStatus(String taskId, String status) {
        TaskInfo info = taskStore.get(taskId);
        if (info != null) {
            info.setStatus(status);
        }
    }

    private boolean isBashSubagent(String subagentType) {
        return subagentType != null && "bash".equalsIgnoreCase(subagentType.trim());
    }

    private String resolveCommandFromPrompt(String prompt) {
        if (prompt == null) return "";
        String normalized = prompt.trim();
        Matcher matcher = COMMAND_PREFIX.matcher(normalized);
        if (matcher.matches()) {
            return matcher.group(1).trim();
        }
        return normalized;
    }

    /**
     * 收集子会话中的工具调用摘要 — 供前端 TaskToolPart.vue 的 metadata.summary 使用。
     *
     * 扫描子会话的所有消息，提取 ToolPart 的 id、tool 名称、状态和标题，
     * 排除 task 工具本身（避免循环引用）。
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> collectChildToolSummary(String childSessionId) {
        List<Map<String, Object>> summary = new java.util.ArrayList<>();
        try {
            List<ChatMessage> childMessages = MessageService.INSTANCE.getMessages(childSessionId);
            if (childMessages == null) return summary;
            for (ChatMessage msg : childMessages) {
                if (msg.getParts() == null) continue;
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() != MsgPartType.TOOL) continue;
                    if ("task".equals(part.getTool())) continue; // 排除嵌套 task 工具
                    ToolState state = part.getState();
                    if (state == null) continue;
                    Map<String, Object> entry = new java.util.LinkedHashMap<>();
                    entry.put("id", part.getId());
                    entry.put("tool", part.getTool());
                    Map<String, Object> stateInfo = new java.util.LinkedHashMap<>();
                    stateInfo.put("status", state.getStatus().getValue());
                    if (state.getTitle() != null) stateInfo.put("title", state.getTitle());
                    entry.put("state", stateInfo);
                    summary.add(entry);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to collect child tool summary for session {}: {}", childSessionId, e.getMessage());
        }
        return summary;
    }

    /**
     * 提取子会话最终文本结论（opencode 风格）：
     * - 优先取最后一条 assistant 消息中的最后一段非空 text；
     * - 退化为会话最后一段非空 text；
     * - 仍为空则返回统一提示，避免主会话仅看到 completed 而无结论。
     */
    private String collectChildFinalText(String childSessionId) {
        try {
            List<ChatMessage> childMessages = MessageService.INSTANCE.getMessages(childSessionId);
            if (childMessages == null || childMessages.isEmpty()) {
                return "子代理执行完成，但未产生文本结论。";
            }
            for (int i = childMessages.size() - 1; i >= 0; i--) {
                ChatMessage msg = childMessages.get(i);
                if (msg == null || msg.getInfo() == null || msg.getParts() == null) continue;
                if (msg.getInfo().getMessageType() != com.winning.ihs.agentrt.msg.core.ChatMsgType.ASSISTANT) continue;
                for (int j = msg.getParts().size() - 1; j >= 0; j--) {
                    MessagePart part = msg.getParts().get(j);
                    if (part != null && part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                        return part.getText();
                    }
                }
            }
            for (int i = childMessages.size() - 1; i >= 0; i--) {
                ChatMessage msg = childMessages.get(i);
                if (msg == null || msg.getParts() == null) continue;
                for (int j = msg.getParts().size() - 1; j >= 0; j--) {
                    MessagePart part = msg.getParts().get(j);
                    if (part != null && part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                        return part.getText();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to collect child final text for session {}: {}", childSessionId, e.getMessage());
        }
        return "子代理执行完成，但未产生文本结论。";
    }

    /**
     * Task info model.
     */
    /** 任务信息模型 */
    public static class TaskInfo {
        private String id; // 任务 ID
        private String description; // 任务描述
        private String subagentType; // 子 Agent 类型
        private String status; // 任务状态
        private String result; // 任务结果
        /** 子智能体会话 ID（task_*_child），并行等待完成后供前端打开子会话 */
        private String childSessionId;
        private long createdAt; // 创建时间戳

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getSubagentType() { return subagentType; }
        public void setSubagentType(String subagentType) { this.subagentType = subagentType; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getResult() { return result; }
        public void setResult(String result) { this.result = result; }
        public String getChildSessionId() { return childSessionId; }
        public void setChildSessionId(String childSessionId) { this.childSessionId = childSessionId; }
        public long getCreatedAt() { return createdAt; }
        public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    }
}