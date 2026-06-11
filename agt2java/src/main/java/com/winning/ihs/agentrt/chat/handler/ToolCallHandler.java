package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * 处理工具调用生命周期：pending → running → completed/error。
 *
 * 权限检查委托给 PermissionGate，工具执行委托给 ToolInvoker。
 */
public class ToolCallHandler {
    private static final Logger log = LoggerFactory.getLogger(ToolCallHandler.class);

    /** Doom-loop 检测阈值 — 对应 TS DOOM_LOOP_THRESHOLD = 3，连续相同工具调用次数超过此值视为死循环 */
    private static final int DOOM_LOOP_THRESHOLD = 3;

    /**
     * 处理 tool-input-start 事件 — 在 ctx.toolcalls 中创建 pending ToolPart。
     *
     * @param callID   工具调用 ID
     * @param toolName 工具名称
     * @param ctx      ProcessorContext
     * @return 创建或已有的 ToolPart
     */
    public static MessagePart handleInputStart(String callID, String toolName, ProcessorContext ctx) {
        return ctx.getOrCreateToolCall(callID, toolName);
    }

    /**
     * 处理完整的工具调用并更新状态。
     *
     * @param toolPart  ToolPart（应处于 running 或 pending 状态）
     * @param callbacks 可用的 ToolCallback 列表
     * @param ctx       ProcessorContext
     * @return 工具结果字符串
     */
    public String handleToolCall(MessagePart toolPart, List<ToolCallback> callbacks,
                                 ProcessorContext ctx) {
        String callId = toolPart.getCallID();
        String toolName = toolPart.getTool();
        ToolState currentState = toolPart.getState();

        log.info("Executing tool: callId={}, name={}, state={}", callId, toolName,
                currentState != null ? currentState.getStatus() : "null");

        // 1. 权限检查
        PermissionResult permResult = PermissionGate.check(toolName, currentState, ctx);
        if (permResult != null && permResult.type == PermissionResultType.DENY) {
            PermissionGate.applyDenied(permResult, toolPart, ctx);
            return permResult.message;
        }

        // 2. 权限通过 — 执行工具
        return ToolInvoker.invoke(toolPart, callbacks, ctx);
    }

    /**
     * 检查同一工具是否使用相同输入被重复调用。
     * 对应 TS ToolCallHandler.isSameToolAndInput。
     */
    public boolean isSameToolAndInput(ChatMessage assistantMsg, String toolName,
                                      Map<String, Object> input) {
        List<MessagePart> parts = assistantMsg.getParts();
        if (parts.size() < DOOM_LOOP_THRESHOLD) return false;

        List<MessagePart> lastThree = parts.subList(
                Math.max(0, parts.size() - DOOM_LOOP_THRESHOLD), parts.size());

        return lastThree.size() == DOOM_LOOP_THRESHOLD &&
                lastThree.stream().allMatch(p ->
                        p.getType() == MsgPartType.TOOL &&
                        p.getTool() != null && p.getTool().equals(toolName) &&
                        p.getState() != null && p.getState().getStatus() != ToolState.ToolStatus.PENDING &&
                        inputEquals(p.getState().getInput(), input)
                );
    }

    private boolean inputEquals(Map<String, Object> a, Map<String, Object> b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.toString().equals(b.toString());
    }
}