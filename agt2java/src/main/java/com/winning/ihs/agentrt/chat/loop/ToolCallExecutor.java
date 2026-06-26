package com.winning.ihs.agentrt.chat.loop;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.handler.ToolResultHandler;
import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.chat.handler.ToolCallHandler;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.tools.base.TaskTool;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.springframework.ai.tool.ToolCallback;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * 工具调用执行器 — 处理一轮流结束后的工具调用批量执行。
 *
 * 从 SessionProcessor.java 提取：工具调用执行循环、buildToolCallSignature()。
 */
public class ToolCallExecutor {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern SUSPEND_FALLBACK_PATTERN =
            Pattern.compile("\"?__suspend\"?\\s*[:=]\\s*true", Pattern.CASE_INSENSITIVE);

    /** 仅交互类工具可挂起会话；read/grep 等返回的文件内容可能含 __suspend 字面量，不得误判。 */
    private static final Set<String> SUSPEND_CAPABLE_TOOLS = Set.of(
            "question", "ask_question", "todo_orchestrate",
            "await_surface", "display_surface");
    private static final String EXECUTION_MODE_PARALLEL = "parallel";
    private static final long TASK_WAIT_TIMEOUT_MS = 10 * 60 * 1000L;

    /**
     * 执行所有待处理的工具调用。
     *
     * @param toolCallParts     待执行的 ToolPart 列表
     * @param ctx               ProcessorContext
     * @param toolCallbacks     可用的 ToolCallback 列表
     * @param sessionId         会话 ID
     * @return 是否检测到 __suspend
     */
    public static boolean executeToolCalls(List<MessagePart> toolCallParts, ProcessorContext ctx,
                                           List<ToolCallback> toolCallbacks, String sessionId) {
        ToolCallHandler toolCallHandler = new ToolCallHandler();
        Set<String> seenToolSignatures = new HashSet<>();
        boolean suspended = false;
        List<PendingTaskCall> pendingTaskCalls = new ArrayList<>();

        for (MessagePart toolPart : toolCallParts) {
            if (MainLoopRunner.isAbortRequested(sessionId)) {
                break;
            }
            adaptTaskExecutionStrategy(toolPart);
            String signature = buildToolCallSignature(toolPart);
            if (!seenToolSignatures.add(signature)) {
                // 同一轮内的重复工具调用兜底去重
                ToolState currentState = toolPart.getState();
                Map<String, Object> toolInput = currentState != null && currentState.getInput() != null
                        ? currentState.getInput() : Map.of();
                Long startTimeRaw = currentState != null ? currentState.getStartTime() : null;
                long startTime = startTimeRaw != null ? startTimeRaw : System.currentTimeMillis();
                MessagePart deduped = MessagePart.builder()
                        .type(MsgPartType.TOOL)
                        .id(toolPart.getId())
                        .sessionID(toolPart.getSessionID())
                        .messageID(toolPart.getMessageID())
                        .callID(toolPart.getCallID())
                        .tool(toolPart.getTool())
                        .state(ToolState.completed(toolInput,
                                "Skipped duplicated tool call in same turn", "", null, startTime))
                        .build();
                ctx.removeToolCall(toolPart.getCallID());
                ctx.getAssistantMessage().getParts().add(deduped);
                continue;
            }

            ContextHolder.set(new InteractRequest.ToolContext(
                    ctx.getAssistantMessage().getInfo().getId(), toolPart.getCallID()));
            ContextHolder.setSessionID(sessionId);
            ContextHolder.setAgentName(ctx.getAssistantMessage().getInfo().getAgent());
            ContextHolder.setModelID(ctx.getModelId());

            String result = toolCallHandler.handleToolCall(toolPart, toolCallbacks, ctx);
            PendingTaskCall pending = parsePendingTaskCall(toolPart, result);
            if (pending != null) {
                pendingTaskCalls.add(pending);
            }

            if (isSuspendResult(result, toolPart.getTool())) {
                suspended = true;
            }

            ContextHolder.clear();

            if (toolCallHandler.isSameToolAndInput(ctx.getAssistantMessage(),
                    toolPart.getTool(), toolPart.getState().getInput())) {
                ctx.setBlocked(true);
            }
        }

        awaitParallelTaskCalls(pendingTaskCalls, sessionId, ctx);

        return suspended;
    }

    /** 模型声明 execution_mode=parallel 时，强制 task 走后台执行以获得真实并行。 */
    static void adaptTaskExecutionStrategy(MessagePart toolPart) {
        if (toolPart == null || toolPart.getState() == null) return;
        if (!"task".equals(toolPart.getTool())) return;
        Map<String, Object> input = toolPart.getState().getInput();
        if (input == null || input.isEmpty()) return;
        Object modeRaw = input.get("execution_mode");
        String mode = modeRaw == null ? "" : String.valueOf(modeRaw).trim().toLowerCase(Locale.ROOT);
        if (!EXECUTION_MODE_PARALLEL.equals(mode)) return;
        Object runBg = input.get("run_in_background");
        if (runBg instanceof Boolean b && b) return;
        Map<String, Object> nextInput = new LinkedHashMap<>(input);
        nextInput.put("run_in_background", true);
        toolPart.getState().setInput(nextInput);
    }

    private static PendingTaskCall parsePendingTaskCall(MessagePart toolPart, String rawResult) {
        if (toolPart == null || !"task".equals(toolPart.getTool())) return null;
        if (rawResult == null || rawResult.isBlank()) return null;
        try {
            Map<String, Object> parsed = MAPPER.readValue(rawResult, new TypeReference<>() {});
            String status = parsed.get("status") == null ? "" : String.valueOf(parsed.get("status"));
            if (!"running".equalsIgnoreCase(status)) return null;
            Object taskIdRaw = parsed.get("taskId");
            if (!(taskIdRaw instanceof String taskId) || taskId.isBlank()) return null;
            return new PendingTaskCall(toolPart.getCallID(), taskId);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void awaitParallelTaskCalls(List<PendingTaskCall> pendingTaskCalls, String sessionId, ProcessorContext ctx) {
        if (pendingTaskCalls == null || pendingTaskCalls.isEmpty()) return;
        for (PendingTaskCall pending : pendingTaskCalls) {
            if (MainLoopRunner.isAbortRequested(sessionId)) return;
            TaskTool.TaskInfo done = TaskTool.awaitTaskCompletion(pending.taskId(), TASK_WAIT_TIMEOUT_MS);
            if (done == null) {
                ToolResultHandler.handleError(pending.callId(), "Parallel subtask timed out: " + pending.taskId(), ctx);
                continue;
            }
            String result = done.getResult() == null ? "" : done.getResult();
            if ("failed".equals(done.getStatus())) {
                ToolResultHandler.handleError(pending.callId(), result.isBlank() ? "Subtask failed" : result, ctx);
            } else {
                Map<String, Object> metadata = resolveParallelTaskMetadata(pending.callId(), done, ctx);
                ToolResultHandler.handleResult(pending.callId(), result, metadata, "", ctx);
            }
        }
    }

    /**
     * 并行后台 task 完成时保留 metadata.sessionId 等字段（此前传 null 会导致前端无法打开子会话）。
     */
    private static Map<String, Object> resolveParallelTaskMetadata(String callId, TaskTool.TaskInfo done,
                                                                   ProcessorContext ctx) {
        String childSessionId = done != null ? done.getChildSessionId() : null;
        MessagePart match = ctx.getToolcalls().get(callId);
        Map<String, Object> runningMeta = match != null && match.getState() != null
                ? match.getState().getMetadata() : null;

        if (childSessionId == null || childSessionId.isBlank()) {
            if (runningMeta != null) {
                Object sid = runningMeta.get("sessionId");
                if (sid != null && !String.valueOf(sid).isBlank()) {
                    childSessionId = String.valueOf(sid);
                }
            }
        }

        String finalText = done != null && done.getResult() != null ? done.getResult() : "";
        if (childSessionId != null && !childSessionId.isBlank()) {
            String subagentType = done != null ? done.getSubagentType() : null;
            Map<String, Object> metadata = TaskTool.completionMetadataForChild(childSessionId, finalText, subagentType);
            if (runningMeta != null) {
                copyIfPresent(runningMeta, metadata, "executionMode");
                copyIfPresent(runningMeta, metadata, "parallelGroupId");
            }
            return metadata;
        }
        if (runningMeta != null && !runningMeta.isEmpty()) {
            return new LinkedHashMap<>(runningMeta);
        }
        return null;
    }

    private static void copyIfPresent(Map<String, Object> from, Map<String, Object> to, String key) {
        if (from.containsKey(key)) {
            to.put(key, from.get(key));
        }
    }

    private record PendingTaskCall(String callId, String taskId) {
    }

    /**
     * 构建工具调用签名（用于去重）。
     */
    static String buildToolCallSignature(MessagePart toolPart) {
        ToolState state = toolPart.getState();
        String raw = state != null ? state.getRaw() : null;
        Map<String, Object> input = state != null ? state.getInput() : null;
        String normalizedArgs = raw != null && !raw.isBlank() ? raw : String.valueOf(input);
        String canonicalTool = toolPart.getTool();
        return canonicalTool + "|" + normalizedArgs;
    }

    /**
     * 识别工具结果中的 suspend 标记。
     *
     * 优先按 JSON 结构解析（兼容 "__suspend": true / "true"），
     * 失败时退化到文本匹配（兼容 Map.toString 的 "__suspend=true"）。
     */
    public static boolean isSuspendResult(String result, String toolName) {
        if (!RequestCtx.isAllowSuspend()) {
            return false;
        }
        if (toolName == null || toolName.isBlank()) {
            return false;
        }
        if (!SUSPEND_CAPABLE_TOOLS.contains(toolName.toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (result == null || result.isBlank()) return false;
        String trimmed = result.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                Map<String, Object> parsed = MAPPER.readValue(trimmed, new TypeReference<>() {});
                Object suspend = parsed.get("__suspend");
                if (suspend instanceof Boolean b) return b;
                if (suspend != null) return Boolean.parseBoolean(String.valueOf(suspend));
            } catch (JsonProcessingException ignored) {
                // Fall through to regex fallback.
            }
        }
        return SUSPEND_FALLBACK_PATTERN.matcher(trimmed).find();
    }
}