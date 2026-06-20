package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;

import java.util.*;
import java.util.concurrent.*;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Subtask execution — mirrors TS LoopSubtask.ts 1:1.
 *
 * TS LoopSubtask.runSubtask(input):
 * 1. Create assistant message with ToolPart (status "running")
 * 2. Create child session and execute via PromptEntry.prompt or TaskTool
 * 3. Update ToolPart state (completed/error)
 * 4. Append synthetic user message asking parent to summarize and continue
 */
public class LoopSubtask {

    private static final Logger log =
            LoggerFactory.getLogger(LoopSubtask.class);

    /** 默认子任务超时时间（毫秒）— 5 分钟 */
    private static final long DEFAULT_TIMEOUT_MS = 300_000L;

    /** 子任务执行线程池 — 用于超时控制 */
    private static final ExecutorService subtaskExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "subtask-worker");
        t.setDaemon(true);
        return t;
    });

    /** TaskTool 已托管父会话 tool part 时的子任务失败 */
    public static class SubtaskExecutionException extends RuntimeException {
        public SubtaskExecutionException(String message) {
            super(message);
        }

        public SubtaskExecutionException(String message, Throwable cause) {
            super(message, cause);
        }
    }



    /**
     * Run a subtask — mirrors TS LoopSubtask.runSubtask(input).
     *
     * Creates a child session, runs the full MainLoop, and returns results
     * to the parent session via a ToolPart state update.
     *
     * @param input RunSubtaskInput with session, task, model details
     */
    public static void runSubtask(RunSubtaskInput input) {
        String sessionId = input.sessionID;
        MessagePart task = input.task;
        String modelId = input.modelID;
        boolean managedByToolCall = input.managedByToolCall;

        String taskAgent = task.getTool() != null ? task.getTool() : "build";
        String taskModelId = modelId;

        if (task.getMetadata() instanceof Map) {
            Map<String, Object> meta = (Map<String, Object>) task.getMetadata();
            if (meta.get("model") instanceof String) taskModelId = (String) meta.get("model");
        }
        final String resolvedModelId = taskModelId; // effectively final for lambda capture

        String taskPrompt = task.getText() != null ? task.getText() : "";
        Map<String, Object> taskToolInput = buildTaskToolInput(taskAgent, taskPrompt, task);

        // === P0-1: 嵌套深度检查 ===
        int currentDepth = input.depth;
        AgentInfo agentInfo = AgentRegistry.get(taskAgent);
        if (agentInfo != null && agentInfo.getMaxDepth() != null) {
            int maxDepth = agentInfo.getMaxDepth();
            if (currentDepth > maxDepth) {
                String rejectMsg = "Nested delegation blocked: agent '" + taskAgent + "' maxDepth=" + maxDepth
                        + ", current depth=" + currentDepth;
                log.warn("Subtask depth {} exceeds maxDepth {} for agent '{}', rejecting delegation",
                        currentDepth, maxDepth, taskAgent);
                if (managedByToolCall) {
                    throw new SubtaskExecutionException(rejectMsg);
                }
                // 直接创建错误 ToolPart，不创建子会话
                ChatMessage rejectAssistant = MessageCreate.createAssistantMessage(sessionId, taskModelId, "wxp-dashscope");
                rejectAssistant.getInfo().setAgent(taskAgent);
                rejectAssistant.getInfo().setFinish("tool-calls");
                MessagePart rejectPart = MessagePart.builder()
                        .type(MsgPartType.TOOL).id("part_tool_task_" + System.nanoTime())
                        .sessionID(sessionId).messageID(rejectAssistant.getInfo().getId())
                        .callID("call_" + System.nanoTime()).tool("task")
                        .state(ToolState.error(taskToolInput, rejectMsg, System.currentTimeMillis()))
                        .build();
                rejectAssistant.getParts().add(rejectPart);
                MessageService.INSTANCE.addMessage(sessionId, rejectAssistant);
                ChatMessage continueMsg = MessageCreate.createUserMessage(sessionId,
                        "The subtask was rejected due to depth limit. Continue with your task.");
                continueMsg.getParts().get(0).setSynthetic(true);
                MessageService.INSTANCE.addMessage(sessionId, continueMsg);
                return;
            }
        }

        MessagePart toolPart = null;
        if (!managedByToolCall) {
            // Create assistant message in parent session (represents the "tool call" step)
            ChatMessage subtaskAssistantMsg = MessageCreate.createAssistantMessage(sessionId, taskModelId,
                    "wxp-dashscope");
            subtaskAssistantMsg.getInfo().setAgent(taskAgent);
            subtaskAssistantMsg.getInfo().setFinish("tool-calls");

            toolPart = MessagePart.builder()
                    .type(MsgPartType.TOOL)
                    .id("part_tool_task_" + System.nanoTime())
                    .sessionID(sessionId)
                    .messageID(subtaskAssistantMsg.getInfo().getId())
                    .callID("call_" + System.nanoTime())
                    .tool("task")
                    .state(ToolState.running(taskToolInput))
                    .build();
            subtaskAssistantMsg.getParts().add(toolPart);
            MessageService.INSTANCE.addMessage(sessionId, subtaskAssistantMsg);
        }

        // Create child session — use pre-generated ID from TaskTool if provided (enables frontend navigation)
        String childSessionId = (input.childSessionId != null && !input.childSessionId.isEmpty())
                ? input.childSessionId
                : UUID.randomUUID().toString();
        log.info("Creating child session {} for subtask (parent={}, depth={}, managed={})",
                childSessionId, sessionId, currentDepth, managedByToolCall);

        // === P0-3: 注册父子会话关系 ===
        SessionHierarchy.INSTANCE.register(sessionId, childSessionId);

        // 解析超时配置（从 agent options 或默认值）
        long timeoutMs = resolveTimeout(agentInfo);

        // 父请求上下文透传：子任务在独立线程执行，ThreadLocal 不自动继承。
        final String ctxUserId = input.userId;
        final String ctxProviderId = input.providerId;
        final String ctxWorkspaceScope = input.workspaceScope;
        final com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef ctxDgSpaceRef = input.dgSpaceRef;

        try {
            Future<ChatMessage> future = subtaskExecutor.submit(() -> {
                boolean ctxApplied = false;
                if (ctxUserId != null && !ctxUserId.isBlank()) {
                    com.winning.ihs.agentrt.base.server.RequestCtx.setCurrent(
                            childSessionId, ctxUserId, ctxProviderId, ctxWorkspaceScope);
                    if (ctxDgSpaceRef != null) {
                        com.winning.ihs.agentrt.base.server.RequestCtx.setDgSpaceRef(ctxDgSpaceRef);
                    }
                    ctxApplied = true;
                }
                try {
                    return ChatService.INSTANCE.prompt(childSessionId, taskPrompt, taskAgent, resolvedModelId);
                } finally {
                    if (ctxApplied) {
                        com.winning.ihs.agentrt.base.server.RequestCtx.clear();
                        com.winning.ihs.agentrt.core.project.InstanceContext.clear();
                    }
                }
            });

            ChatMessage childResultMsg;
            try {
                childResultMsg = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException te) {
                future.cancel(true);
                String timeoutMsg = "Subtask timed out after " + (timeoutMs / 1000) + "s (agent=" + taskAgent + ")";
                log.warn(timeoutMsg);
                if (managedByToolCall) {
                    throw new SubtaskExecutionException(timeoutMsg, te);
                }
                toolPart.setState(ToolState.error(
                        taskToolInput, timeoutMsg, toolPart.getState().getStartTime()));
                MessageService.INSTANCE.updatePart(toolPart);
                appendContinueMessage(sessionId);
                return;
            } catch (ExecutionException ee) {
                Throwable cause = ee.getCause() != null ? ee.getCause() : ee;
                if (managedByToolCall) {
                    if (cause instanceof RuntimeException) {
                        throw (RuntimeException) cause;
                    }
                    throw new SubtaskExecutionException(cause.getMessage(), cause);
                }
                if (cause instanceof Exception) {
                    throw (Exception) cause;
                }
                throw ee;
            }

            String childResult;
            if (childResultMsg != null) {
                childResult = childResultMsg.getParts().stream()
                        .filter(p -> p.getType() == MsgPartType.TEXT)
                        .map(MessagePart::getText)
                        .findFirst()
                        .orElse("Subtask completed with no text output");
            } else {
                childResult = "Subtask completed but produced no output";
            }

            if (!managedByToolCall) {
                toolPart.setState(ToolState.completed(
                        taskToolInput, childResult, "Subtask", null,
                        toolPart.getState().getStartTime()));
                MessageService.INSTANCE.updatePart(toolPart);
            }
            log.info("Subtask completed for session {} (child={})", sessionId, childSessionId);

        } catch (SubtaskExecutionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Subtask execution error for session {}: {}", sessionId, e.getMessage(), e);
            if (managedByToolCall) {
                if (e instanceof RuntimeException) {
                    throw (RuntimeException) e;
                }
                throw new SubtaskExecutionException(e.getMessage(), e);
            }
            toolPart.setState(ToolState.error(
                    taskToolInput, e.getMessage(), toolPart.getState().getStartTime()));
            MessageService.INSTANCE.updatePart(toolPart);
        } finally {
            SessionHierarchy.INSTANCE.unregister(childSessionId);
        }

        if (!managedByToolCall) {
            appendContinueMessage(sessionId);
        }
    }

    /** 追加剧续处理的 synthetic user 消息 */
    private static void appendContinueMessage(String sessionId) {
        ChatMessage continueMsg = MessageCreate.createUserMessage(sessionId,
                "Summarize the task tool output above and continue with your task.");
        continueMsg.getParts().get(0).setSynthetic(true);
        MessageService.INSTANCE.addMessage(sessionId, continueMsg);
    }

    /** 从 AgentInfo.options 解析超时配置，默认 300s */
    private static long resolveTimeout(AgentInfo agentInfo) {
        if (agentInfo != null && agentInfo.getOptions() != null) {
            Object timeout = agentInfo.getOptions().get("subtaskTimeoutMs");
            if (timeout instanceof Number n) return n.longValue();
        }
        return DEFAULT_TIMEOUT_MS;
    }

    /** task 工具 part 的 input：写入子智能体名，供前端展示 */
    private static Map<String, Object> buildTaskToolInput(String taskAgent, String taskPrompt, MessagePart task) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("prompt", taskPrompt);
        input.put("subagent_type", taskAgent);
        if (task.getMetadata() instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) task.getMetadata();
            Object desc = meta.get("description");
            if (desc instanceof String) {
                String description = ((String) desc).trim();
                if (!description.isEmpty()) {
                    input.put("description", description);
                }
            }
        }
        return input;
    }
}
