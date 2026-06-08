package com.winning.ihs.agentrt.chat.handler;

import java.util.Map;

/**
    * 工具输入阶段事件对象（start/delta/end）
 */
final class ToolPhaseEvent {
    private final StreamPhase phase;
    private final String callId;
    private final String toolName;
    private final String rawInput;
    private final Map<String, Object> parsedInput;
    private final String sessionId;
    private final String messageId;
    private final boolean emit;

    private ToolPhaseEvent(StreamPhase phase,
                           String callId,
                           String toolName,
                           String rawInput,
                           Map<String, Object> parsedInput,
                           String sessionId,
                           String messageId,
                           boolean emit) {
        this.phase = phase;
        this.callId = callId;
        this.toolName = toolName;
        this.rawInput = rawInput;
        this.parsedInput = parsedInput;
        this.sessionId = sessionId;
        this.messageId = messageId;
        this.emit = emit;
    }

    static ToolPhaseEvent of(StreamPhase phase,
                             String callId,
                             String toolName,
                             String rawInput,
                             Map<String, Object> parsedInput,
                             String sessionId,
                             String messageId,
                             boolean emit) {
        return new ToolPhaseEvent(phase, callId, toolName, rawInput, parsedInput, sessionId, messageId, emit);
    }

    StreamPhase getPhase() { return phase; }
    String getCallId() { return callId; }
    String getToolName() { return toolName; }
    String getRawInput() { return rawInput; }
    Map<String, Object> getParsedInput() { return parsedInput; }
    String getSessionId() { return sessionId; }
    String getMessageId() { return messageId; }
    boolean shouldEmit() { return emit; }
}
