package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工具输入统一阶段处理器（START/DELTA/END）。
 */
final class ToolPhaseHandler {

    private ToolPhaseHandler() {}

    static void handle(ToolPhaseEvent event, ProcessorContext ctx) {
        if (event == null) {
            return;
        }
        MessagePart existing = ctx.getOrCreateToolCall(event.getCallId(), event.getToolName());
        switch (event.getPhase()) {
            case START, DELTA -> handlePending(event, existing, ctx);
            case END -> handleRunning(event, existing, ctx);
        }
    }

    private static void handlePending(ToolPhaseEvent event, MessagePart existing, ProcessorContext ctx) {
        Map<String, Object> input = existing.getState() != null ? existing.getState().getInput() : Map.of();
        Map<String, Object> mergedInput = new LinkedHashMap<>(input != null ? input : Map.of());
        if (event.getParsedInput() != null && !event.getParsedInput().isEmpty()) {
            mergedInput.putAll(event.getParsedInput());
        }
        Long startTime = existing.getState() != null ? existing.getState().getStartTime() : null;
        if (startTime == null) {
            startTime = System.currentTimeMillis();
        }
        String raw = event.getRawInput() != null ? event.getRawInput() : "";
        ToolState.ToolStatus status = ToolState.ToolStatus.PENDING;
        if (existing.getState() != null && existing.getState().getStatus() == ToolState.ToolStatus.RUNNING) {
            // 参数已 input_end，后续增量只更新 input/raw，勿降回 pending
            status = ToolState.ToolStatus.RUNNING;
        }
        MessagePart pending = MessagePart.builder().type(MsgPartType.TOOL)
                .id(existing.getId()).sessionID(event.getSessionId()).messageID(event.getMessageId())
                .callID(event.getCallId()).tool(event.getToolName())
                .metadata(existing.getMetadata())
                .state(ToolState.builder()
                        .status(status)
                        .input(mergedInput)
                        .raw(raw)
                        .startTime(startTime)
                        .build())
                .build();
        ctx.updateToolCall(event.getCallId(), pending);
        persistPart(pending);
        if (event.shouldEmit()) {
            ctx.emitPartUpdated(pending, null);
        }
    }

    private static void handleRunning(ToolPhaseEvent event, MessagePart existing, ProcessorContext ctx) {
        Map<String, Object> existingInput = existing.getState() != null && existing.getState().getInput() != null
                ? existing.getState().getInput()
                : Map.of();
        Map<String, Object> parsed = event.getParsedInput() != null ? event.getParsedInput() : Map.of();
        Map<String, Object> mergedInput = new LinkedHashMap<>(existingInput);
        if (!parsed.isEmpty()) {
            mergedInput.putAll(parsed);
        }
        Long startTime = existing.getState() != null ? existing.getState().getStartTime() : null;
        if (startTime == null) {
            startTime = System.currentTimeMillis();
        }
        String raw = event.getRawInput() != null ? event.getRawInput() : "";
        if (raw.isEmpty() && existing.getState() != null && existing.getState().getRaw() != null) {
            raw = existing.getState().getRaw();
        }
        MessagePart running = MessagePart.builder().type(MsgPartType.TOOL)
                .id(existing.getId()).sessionID(event.getSessionId()).messageID(event.getMessageId())
                .callID(event.getCallId()).tool(event.getToolName())
                .metadata(existing.getMetadata())
                .state(ToolState.builder()
                        .status(ToolState.ToolStatus.RUNNING)
                        .input(mergedInput)
                        .raw(raw)
                        .startTime(startTime)
                        .build())
                .build();
        ctx.updateToolCall(event.getCallId(), running);
        persistPart(running);
        if (event.shouldEmit()) {
            ctx.emitPartUpdated(running, null);
        }
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }
}
