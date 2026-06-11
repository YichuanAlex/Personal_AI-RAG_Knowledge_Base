package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;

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

        String taskAgent = task.getTool() != null ? task.getTool() : "build";
        String taskModelId = modelId;

        if (task.getMetadata() instanceof Map) {
            Map<String, Object> meta = (Map<String, Object>) task.getMetadata();
            if (meta.get("model") instanceof String) taskModelId = (String) meta.get("model");
        }
        final String resolvedModelId = taskModelId; // effectively final for lambda capture

        String taskPrompt = task.getText() != null ? task.getText() : "";

        // === P0-1: 嵌套深度检查 ===
        int currentDepth = input.depth;
        AgentInfo agentInfo = AgentRegistry.get(taskAgent);
        if (agentInfo != null && agentInfo.getMaxDepth() != null) {
            int maxDepth = agentInfo.getMaxDepth();
            if (currentDepth > maxDepth) {
                log.warn("Subtask depth {} exceeds maxDepth {} for agent '{}', rejecting delegation",
                        currentDepth, maxDepth, taskAgent);
                // 直接创建错误 ToolPart，不创建子会话
                ChatMessage rejectMsg = MessageCreate.createAssistantMessage(sessionId, taskModelId, "wxp-dashscope");
                rejectMsg.getInfo().setAgent(taskAgent);
                rejectMsg.getInfo().setFinish("tool-calls");
                MessagePart rejectPart = MessagePart.builder()
                        .type(MsgPartType.TOOL).id("part_tool_task_" + System.nanoTime())
                        .sessionID(sessionId).messageID(rejectMsg.getInfo().getId())
                        .callID("call_" + System.nanoTime()).tool("task")
                        .state(ToolState.error(Map.of("prompt", taskPrompt),
                                "Nested delegation blocked: agent '" + taskAgent + "' maxDepth=" + maxDepth
                                        + ", current depth=" + currentDepth,
                                System.currentTimeMillis()))
                        .build();
                rejectMsg.getParts().add(rejectPart);
                // 写穿透：组装完成后整体落库 + 入缓存
                MessageService.INSTANCE.addMessage(sessionId, rejectMsg);
                ChatMessage continueMsg = MessageCreate.createUserMessage(sessionId,
                        "The subtask was rejected due to depth limit. Continue with your task.");
                continueMsg.getParts().get(0).setSynthetic(true);
                MessageService.INSTANCE.addMessage(sessionId, continueMsg);
                return;
            }
        }

        // Create assistant message in parent session (represents the "tool call" step)
        ChatMessage subtaskAssistantMsg = MessageCreate.createAssistantMessage(sessionId, taskModelId,
                "wxp-dashscope");
        subtaskAssistantMsg.getInfo().setAgent(taskAgent);
        subtaskAssistantMsg.getInfo().setFinish("tool-calls");

        // Create ToolPart (running state) on the assistant message
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_task_" + System.nanoTime())
                .sessionID(sessionId)
                .messageID(subtaskAssistantMsg.getInfo().getId())
                .callID("call_" + System.nanoTime())
                .tool("task")
                .state(ToolState.running(Map.of("prompt", taskPrompt)))
                .build();
        subtaskAssistantMsg.getParts().add(toolPart);
        // 写穿透：组装好 running toolPart 后整体落库 + 入缓存
        MessageService.INSTANCE.addMessage(sessionId, subtaskAssistantMsg);

        // Create child session — use pre-generated ID from TaskTool if provided (enables frontend navigation)
        String childSessionId = (input.childSessionId != null && !input.childSessionId.isEmpty())
                ? input.childSessionId
                : UUID.randomUUID().toString();
        log.info("Creating child session {} for subtask (parent={}, depth={})", childSessionId, sessionId, currentDepth);

        // === P0-3: 注册父子会话关系 ===
        SessionHierarchy.INSTANCE.register(sessionId, childSessionId);

        // 解析超时配置（从 agent options 或默认值）
        long timeoutMs = resolveTimeout(agentInfo);

        try {
            // === P0-2: 超时控制 — 使用 Future.get(timeout) ===
            Future<ChatMessage> future = subtaskExecutor.submit(() ->
                    PromptService.INSTANCE.prompt(childSessionId, taskPrompt, taskAgent, resolvedModelId));

            ChatMessage childResultMsg;
            try {
                childResultMsg = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException te) {
                future.cancel(true);
                String timeoutMsg = "Subtask timed out after " + (timeoutMs / 1000) + "s (agent=" + taskAgent + ")";
                log.warn(timeoutMsg);
                toolPart.setState(ToolState.error(
                        Map.of("prompt", taskPrompt), timeoutMsg, toolPart.getState().getStartTime()));
                MessageService.INSTANCE.updatePart(toolPart); // 写穿透：落库 toolPart 状态变更
                appendContinueMessage(sessionId);
                return;
            } catch (ExecutionException ee) {
                throw ee.getCause() instanceof Exception ? (Exception) ee.getCause() : ee;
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

            // Update ToolPart to completed state
            toolPart.setState(ToolState.completed(
                    Map.of("prompt", taskPrompt), childResult, "Subtask", null,
                    toolPart.getState().getStartTime()));
            MessageService.INSTANCE.updatePart(toolPart); // 写穿透：落库 toolPart 完成状态
            log.info("Subtask completed for session {} (child={})", sessionId, childSessionId);

        } catch (Exception e) {
            log.error("Subtask execution error for session {}: {}", sessionId, e.getMessage(), e);
            toolPart.setState(ToolState.error(
                    Map.of("prompt", taskPrompt), e.getMessage(), toolPart.getState().getStartTime()));
            MessageService.INSTANCE.updatePart(toolPart); // 写穿透：落库 toolPart 错误状态
        } finally {
            // === P0-3: 注销父子会话关系 ===
            SessionHierarchy.INSTANCE.unregister(childSessionId);
        }

        // Append synthetic user message — mirrors TS LoopSubtask appending continue prompt
        appendContinueMessage(sessionId);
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
}