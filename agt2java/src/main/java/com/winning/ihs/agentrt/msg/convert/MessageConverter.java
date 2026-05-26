package com.winning.ihs.agentrt.msg.convert;

import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import org.springframework.ai.chat.messages.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Converts MessageV2 messages to Spring AI ModelMessages for ChatModel calls.
 * Mirrors TS session/msgv2/MessageConverter.ts.
 */
// 消息转换器，将 MessageV2 消息转换为 Spring AI 的 ModelMessage 以供 ChatModel 调用，对应 TS 侧的 MessageConverter.ts
public class MessageConverter {

    /**
     * Convert a list of MessageV2 messages into Spring AI messages for ChatModel.
     * Delegates to toUserMessage, toAssistantMessage, and toSystemMessage.
     */
    public static List<Message> toModelMessages(
            List<ChatMessage> messages) {

        List<Message> result = new ArrayList<>();

        // 遍历消息列表，按类型分别转换
        for (ChatMessage msg : messages) {
            MessageInfo info = msg.getInfo();

            switch (info.getType()) {
                case USER -> result.addAll(toUserMessage(msg));
                case ASSISTANT -> result.addAll(toAssistantMessage(msg));
                case SYSTEM -> result.addAll(toSystemMessage(msg));
            }
        }

        return result;
    }

    /**
     * Convert a USER message: collect text parts into a UserMessage.
     */
    static List<Message> toUserMessage(ChatMessage msg) {
        // 收集文本内容并构建 UserMessage
        StringBuilder text = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                text.append(part.getText());
            }
        }
        if (text.length() > 0) {
            return List.of(new UserMessage(text.toString()));
        }
        return List.of();
    }

    /**
     * Convert an ASSISTANT message: text content + tool calls + tool responses.
     */
    static List<Message> toAssistantMessage(ChatMessage msg) {
        List<Message> result = new ArrayList<>();
        // 分类收集助手消息中的文本内容和工具调用部分
        List<MessagePart> toolParts = new ArrayList<>();
        StringBuilder textContent = new StringBuilder();

        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                textContent.append(part.getText());
            } else if (part.getType() == MsgPartType.TOOL) {
                toolParts.add(part);
            }
        }

        // 若存在工具调用部分，构建包含工具调用的 AssistantMessage 和对应的 ToolResponseMessage
        if (!toolParts.isEmpty()) {
            AssistantMessage.Builder assistantBuilder = AssistantMessage.builder();
            if (textContent.length() > 0) {
                assistantBuilder.content(textContent.toString());
            }
            List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
            for (MessagePart tp : toolParts) {
                // 为工具调用生成调用 ID（若缺失则用纳秒时间戳构造）
                String callId = tp.getCallID() != null ? tp.getCallID() : "call_" + System.nanoTime();
                String toolName = tp.getTool() != null ? tp.getTool() : "unknown";
                toolCalls.add(new AssistantMessage.ToolCall(callId, "function", toolName, buildArgsJson(tp)));
            }
            assistantBuilder.toolCalls(toolCalls);
            result.add(assistantBuilder.build());

            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
            for (MessagePart tp : toolParts) {
                ToolState state = tp.getState();
                if (state != null && state.getOutput() != null) {
                    // 为工具调用生成调用 ID（若缺失则用纳秒时间戳构造）
                String callId = tp.getCallID() != null ? tp.getCallID() : "call_" + System.nanoTime();
                    String toolName = tp.getTool() != null ? tp.getTool() : "unknown";
                    responses.add(new ToolResponseMessage.ToolResponse(callId, toolName, state.getOutput()));
                }
            }
            if (!responses.isEmpty()) {
                result.add(ToolResponseMessage.builder().responses(responses).build());
            }
        // 若无工具调用但有文本内容，构建纯文本 AssistantMessage
        } else if (textContent.length() > 0) {
            result.add(new AssistantMessage(textContent.toString()));
        }
        return result;
    }

    /**
     * Convert a SYSTEM message: collect text parts into a SystemMessage.
     */
    static List<Message> toSystemMessage(ChatMessage msg) {
        List<Message> result = new ArrayList<>();
        for (MessagePart part : msg.getParts()) {
            if ((part.getType() == MsgPartType.TEXT || part.getType() == MsgPartType.COMPACT) && part.getText() != null) {
                result.add(new SystemMessage(part.getText()));
            }
        }
        return result;
    }

    /**
     * Extract tool result messages from an assistant message's tool parts.
     */
    public static List<Message> toToolResultMessages(
            ChatMessage assistantMessage) {

        List<MessagePart> toolParts = assistantMessage.getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TOOL)
                .toList();

        if (toolParts.isEmpty()) return List.of();

        List<Message> result = new ArrayList<>();

        List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
        for (MessagePart tp : toolParts) {
            // 为工具调用生成调用 ID（若缺失则用纳秒时间戳构造）
                String callId = tp.getCallID() != null ? tp.getCallID() : "call_" + System.nanoTime();
            String toolName = tp.getTool() != null ? tp.getTool() : "unknown";
            toolCalls.add(new AssistantMessage.ToolCall(callId, "function", toolName, buildArgsJson(tp)));
        }
        result.add(AssistantMessage.builder().toolCalls(toolCalls).build());

        List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
        for (MessagePart tp : toolParts) {
            ToolState state = tp.getState();
            // 为工具调用生成调用 ID（若缺失则用纳秒时间戳构造）
                String callId = tp.getCallID() != null ? tp.getCallID() : "call_" + System.nanoTime();
            String toolName = tp.getTool() != null ? tp.getTool() : "unknown";
            String output = state != null && state.getOutput() != null ? state.getOutput() : "";
            responses.add(new ToolResponseMessage.ToolResponse(callId, toolName, output));
        }
        result.add(ToolResponseMessage.builder().responses(responses).build());

        return result;
    }

    // 构建工具调用参数的 JSON 字符串，优先使用 raw 字段，其次序列化 input 字段
    private static String buildArgsJson(MessagePart tp) {
        ToolState state = tp.getState();
        if (state == null) return "{}";
        if (state.getRaw() != null && !state.getRaw().isEmpty()) return state.getRaw();
        if (state.getInput() != null) return toJsonString(state.getInput());
        return "{}";
    }

    // 将 Map 序列化为 JSON 字符串，优先使用 Jackson，失败时手动拼接
    private static String toJsonString(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return "{}";
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.writeValueAsString(map);
        } catch (Exception e) {
            // Jackson 序列化失败时，降级为手动拼接 JSON
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                if (!first) sb.append(",");
                sb.append("\"").append(entry.getKey()).append("\":");
                Object val = entry.getValue();
                if (val instanceof String) sb.append("\"").append(val).append("\"");
                else if (val instanceof Number) sb.append(val);
                else if (val instanceof Boolean) sb.append(val);
                else sb.append("\"").append(val != null ? val.toString() : "null").append("\"");
                first = false;
            }
            sb.append("}");
            return sb.toString();
        }
    }
}