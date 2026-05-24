package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;

import java.util.*;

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

        String taskPrompt = task.getText() != null ? task.getText() : "";

        // Create assistant message in parent session (represents the "tool call" step)
        ChatMessage subtaskAssistantMsg = MessageCreate.createAssistantMessage(sessionId, taskModelId,
                "wxp-dashscope");
        subtaskAssistantMsg.getInfo().setAgent(taskAgent);
        subtaskAssistantMsg.getInfo().setFinish("tool-calls");
        MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.getMessages(sessionId).add(subtaskAssistantMsg);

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

        // Create child session and execute subtask
        String childSessionId = UUID.randomUUID().toString();
        log.info("Creating child session {} for subtask (parent={})", childSessionId, sessionId);

        try {
            ChatMessage childResultMsg = PromptService.INSTANCE.prompt(
                    childSessionId, taskPrompt, taskAgent, taskModelId);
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
            log.info("Subtask completed for session {} (child={})", sessionId, childSessionId);

        } catch (Exception e) {
            log.error("Subtask execution error for session {}: {}", sessionId, e.getMessage(), e);
            toolPart.setState(ToolState.error(
                    Map.of("prompt", taskPrompt), e.getMessage(), toolPart.getState().getStartTime()));
        }

        // Append synthetic user message — mirrors TS LoopSubtask appending continue prompt
        ChatMessage continueMsg = MessageCreate.createUserMessage(sessionId,
                "Summarize the task tool output above and continue with your task.");
        continueMsg.getParts().get(0).setSynthetic(true);
        MessageService.INSTANCE.getMessages(sessionId).add(continueMsg);
    }
}