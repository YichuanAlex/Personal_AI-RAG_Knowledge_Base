package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.List;
import java.util.Map;

/**
 * Handles tool result and tool error events.
 * Mirrors TS ToolResultHandler.ts 1:1.
 *
 * Methods: handleResult(value, ctx), handleError(value, ctx)
 */
public class ToolResultHandler {
    /**
     * Handle successful tool result — update ToolPart to completed state.
     * Mirrors TS ToolResultHandler.handleResult(value, ctx).
     */
    public static void handleResult(String toolCallId, String output,
                                     Map<String, Object> metadata, String title,
                                     ProcessorContext ctx) {
        MessagePart match = ctx.getToolcalls().get(toolCallId);
        if (match == null || match.getState() == null ||
                match.getState().getStatus() != ToolState.ToolStatus.RUNNING) {
            return;
        }

        // Build completed state (mirrors TS Object.assign + state: { status: "completed", ... })
        ToolState completedState = ToolState.completed(
                match.getState().getInput(),
                output != null ? output : "",
                title != null ? title : "",
                metadata,
                match.getState().getStartTime()
        );

        // Update the part (mirrors TS Session.updatePart)
        MessagePart updated = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(match.getId())
                .sessionID(match.getSessionID())
                .messageID(match.getMessageID())
                .callID(match.getCallID())
                .tool(match.getTool())
                .state(completedState)
                .build();

        persistPart(updated);
        ctx.updateToolCall(toolCallId, updated);
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        parts.removeIf(p -> p.getType() == MsgPartType.TOOL && toolCallId.equals(p.getCallID()));
        parts.add(updated);

        // Remove from toolcalls map (mirrors TS delete ctx.toolcalls[value.toolCallId])
        ctx.removeToolCall(toolCallId);
        ctx.emitPartUpdated(updated, null);

        ctx.emit("assistant.tool.result", Map.of(
                "callId", toolCallId,
                "toolName", match.getTool(),
                "output", output != null ? output : ""
        ));
    }

    /**
     * Handle running tool update — keep ToolPart in running state but attach
     * output/title/metadata so frontend can show live task info.
     */
    public static void handleRunning(String toolCallId, String output,
                                     Map<String, Object> metadata, String title,
                                     ProcessorContext ctx) {
        MessagePart match = ctx.getToolcalls().get(toolCallId);
        if (match == null || match.getState() == null ||
                match.getState().getStatus() != ToolState.ToolStatus.RUNNING) {
            return;
        }

        ToolState runningState = ToolState.builder()
                .status(ToolState.ToolStatus.RUNNING)
                .input(match.getState().getInput())
                .output(output != null ? output : "")
                .title(title != null ? title : "")
                .metadata(metadata)
                .startTime(match.getState().getStartTime())
                .build();

        MessagePart updated = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(match.getId())
                .sessionID(match.getSessionID())
                .messageID(match.getMessageID())
                .callID(match.getCallID())
                .tool(match.getTool())
                .state(runningState)
                .build();

        persistPart(updated);
        ctx.updateToolCall(toolCallId, updated);
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        parts.removeIf(p -> p.getType() == MsgPartType.TOOL && toolCallId.equals(p.getCallID()));
        parts.add(updated);
        ctx.emitPartUpdated(updated, null);
    }

    /**
     * Handle tool error — update ToolPart to error state, possibly set ctx.blocked.
     * Mirrors TS ToolResultHandler.handleError(value, ctx).
     */
    public static void handleError(String toolCallId, String errorMsg,
                                    ProcessorContext ctx) {
        MessagePart match = ctx.getToolcalls().get(toolCallId);
        if (match == null || match.getState() == null ||
                match.getState().getStatus() != ToolState.ToolStatus.RUNNING) {
            return;
        }

        // Build error state (mirrors TS state: { status: "error", ... })
        ToolState errorState = ToolState.error(
                match.getState().getInput(),
                errorMsg,
                match.getState().getStartTime()
        );

        // Update the part (mirrors TS Session.updatePart)
        MessagePart updated = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(match.getId())
                .sessionID(match.getSessionID())
                .messageID(match.getMessageID())
                .callID(match.getCallID())
                .tool(match.getTool())
                .state(errorState)
                .build();

        persistPart(updated);
        ctx.updateToolCall(toolCallId, updated);
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        parts.removeIf(p -> p.getType() == MsgPartType.TOOL && toolCallId.equals(p.getCallID()));
        parts.add(updated);

        // Check for RejectedError — set ctx.blocked (mirrors TS Permission.RejectedError check)
        if (errorMsg.contains("rejected") || errorMsg.contains("Permission denied")) {
            ctx.setBlocked(ctx.isShouldBreak());
        }

        // Remove from toolcalls map (mirrors TS delete ctx.toolcalls[value.toolCallId])
        ctx.removeToolCall(toolCallId);
        ctx.emitPartUpdated(updated, null);

        ctx.emit("assistant.tool.error", Map.of(
                "callId", toolCallId,
                "toolName", match.getTool(),
                "error", errorMsg
        ));
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }
}