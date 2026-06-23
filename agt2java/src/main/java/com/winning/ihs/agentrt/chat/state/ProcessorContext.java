package com.winning.ihs.agentrt.chat.state;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import java.util.*;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import org.springframework.ai.chat.messages.Message;


/**
 * 每个流管理可变状态，在处理器间共享。对应 TS ProcessorContext 接口。
 *
 * SSE 事件发送已委托给 SseEventEmitter。
 */
public class ProcessorContext {

    // ===== 输入 =====

    private final ChatMessage assistantMessage; // 当前助手消息
    private final String sessionID; // 会话 ID
    private final String modelId; // 模型 ID
    private final String providerId; // Provider ID
    private final SseEventEmitter sse; // SSE 事件发送器

    // ===== 可变状态 =====

    private final Map<String, MessagePart> toolcalls = new LinkedHashMap<>(); // 工具调用注册表
    private String snapshot; // 快照 ID
    private boolean blocked = false; // 是否阻塞
    private int attempt = 0; // 重试次数
    private boolean needsCompaction = false; // 是否需要压缩
    private MessagePart currentText; // 当前文本 Part
    private final Map<String, MessagePart> reasoningMap = new LinkedHashMap<>(); // 推理 Part 注册表
    private boolean shouldBreak = true; // 阻塞后是否应中断
        private boolean suspended = false; // 是否已挂起（交互等待）
    private Message nudgeMessage = null; // 轮次间传递的 nudge 提醒（仅保留一条，避免累积）
    private int step = 0; // 轮次计数
    private int planTodoNudgeCount = 0; // Plan 模式：强制收束 todo_add 的提醒次数
    private int autoExecuteNudgeCount = 0; // 非 Plan 模式：todo_add 后推动自动执行的提醒次数
    private int finalReportNudgeCount = 0; // 批量执行：全部待办完成后推动输出完整报告
    private int todoExecutionNudgeCount = 0; // 单条待办执行：过早宣称全部完成时的纠正次数
    private Long llmRequestStartedAt; // chatModel.stream 发出时刻（毫秒）
    private MessagePart currentStepStart; // 当前 step-start part（含 TTFT 元数据）
    private boolean firstChunkRecorded;

    public ProcessorContext(ChatMessage assistantMessage, String sessionID,
                            String modelId, String providerId, GlobalBus eventBus) {
        this.assistantMessage = assistantMessage;
        this.sessionID = sessionID;
        this.modelId = modelId;
        this.providerId = providerId;
        this.sse = new SseEventEmitter(sessionID, eventBus);
    }

    public int incrementStep() { return ++step; }

    /** 发送 SSE 事件（委托给 SseEventEmitter） */
    public void emit(String eventType, Map<String, Object> payload) {
        sse.emit(eventType, payload);
    }

    /** 推送 message.part.updated 事件 */
    public void emitPartUpdated(MessagePart part, String delta) {
        sse.emitPartUpdated(part, delta);
    }

    /** 推送 message.updated 事件 */
    public void emitMessageUpdated(MessageInfo info) {
        sse.emitMessageUpdated(info);
    }

    /** 创建或获取 ToolPart */
    public MessagePart getOrCreateToolCall(String callID, String toolName) {
        return toolcalls.computeIfAbsent(callID, id ->
                MessagePart.toolPartPending(
                        Identifier.ascending("part"), sessionID,
                        assistantMessage.getInfo().getId(), id, toolName));
    }

    public void updateToolCall(String callID, MessagePart updatedPart) {
        toolcalls.put(callID, updatedPart);
    }

    public void removeToolCall(String callID) { toolcalls.remove(callID); }

    public boolean hasToolCalls() { return !toolcalls.isEmpty(); }

    public List<MessagePart> getToolCallParts() {
        return new ArrayList<>(toolcalls.values());
    }

    /** 重置状态以进入下一轮迭代 */
    public void resetForNextIteration() {
        toolcalls.clear();
        currentText = null;
        reasoningMap.clear();
        snapshot = null;
        needsCompaction = false;
        currentStepStart = null;
        firstChunkRecorded = false;
    }

    /** 记录 LLM 首包耗时（TTFT），写入 step-start part metadata 并推送 SSE */
    public void recordFirstChunkIfNeeded(String kind) {
        if (firstChunkRecorded || currentStepStart == null || kind == null || kind.isBlank()) {
            return;
        }
        firstChunkRecorded = true;
        Long requestAt = currentStepStart.getStartTime();
        if (requestAt == null) {
            return;
        }
        long ttftMs = Math.max(0L, System.currentTimeMillis() - requestAt);
        Map<String, Object> meta = currentStepStart.getMetadata();
        Map<String, Object> nextMeta = meta != null ? new LinkedHashMap<>(meta) : new LinkedHashMap<>();
        nextMeta.put("ttftMs", ttftMs);
        nextMeta.put("firstChunkKind", kind);
        currentStepStart.setMetadata(nextMeta);
        if (MessageService.INSTANCE != null) {
            MessageService.INSTANCE.updatePart(currentStepStart);
        }
        emitPartUpdated(currentStepStart, null);
    }

    public void setAttempt(int attempt) { this.attempt = attempt; }
    public void setBlocked(boolean blocked) { this.blocked = blocked; }

    public void blocked(String reason) {
        this.blocked = true;
        sse.blocked(reason);
    }

    public void setNeedsCompaction(boolean needsCompaction) { this.needsCompaction = needsCompaction; }
    public void setSnapshot(String snapshot) { this.snapshot = snapshot; }
    public void setCurrentText(MessagePart currentText) { this.currentText = currentText; }
    public void setSuspended(boolean suspended) { this.suspended = suspended; }

    public void setLlmRequestStartedAt(Long llmRequestStartedAt) {
        this.llmRequestStartedAt = llmRequestStartedAt;
    }

    public Long getLlmRequestStartedAt() { return llmRequestStartedAt; }

    public void setCurrentStepStart(MessagePart currentStepStart) {
        this.currentStepStart = currentStepStart;
    }

    public MessagePart getCurrentStepStart() { return currentStepStart; }

    public int incrementPlanTodoNudgeCount() { return ++planTodoNudgeCount; }

    public int getPlanTodoNudgeCount() { return planTodoNudgeCount; }

    public int incrementAutoExecuteNudgeCount() { return ++autoExecuteNudgeCount; }

    public int getAutoExecuteNudgeCount() { return autoExecuteNudgeCount; }

    public int incrementFinalReportNudgeCount() { return ++finalReportNudgeCount; }

    public int getFinalReportNudgeCount() { return finalReportNudgeCount; }

    public int incrementTodoExecutionNudgeCount() { return ++todoExecutionNudgeCount; }

    public int getTodoExecutionNudgeCount() { return todoExecutionNudgeCount; }

    public boolean isBlocked() { return blocked; }
    public boolean isNeedsCompaction() { return needsCompaction; }
    public boolean isShouldBreak() { return shouldBreak; }
    public boolean isSuspended() { return suspended; }

    public void setNudgeMessage(Message nudgeMessage) { this.nudgeMessage = nudgeMessage; }
    public Message getNudgeMessage() { return nudgeMessage; }

    public Map<String, MessagePart> getToolcalls() { return toolcalls; }

    // ===== Getters =====

    public ChatMessage getAssistantMessage() { return assistantMessage; }
    public String getSessionID() { return sessionID; }
    public String getModelId() { return modelId; }
    public String getProviderId() { return providerId; }
    public SseEventEmitter getSse() { return sse; }
    public Map<String, MessagePart> getReasoningMap() { return reasoningMap; }
    public int getAttempt() { return attempt; }
    public int getStep() { return step; }
    public String getSnapshot() { return snapshot; }
    public MessagePart getCurrentText() { return currentText; }

}