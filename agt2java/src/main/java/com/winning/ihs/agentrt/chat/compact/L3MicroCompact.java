package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import java.util.ArrayList;
import java.util.List;

/**
 * L3 微压缩 — 不消耗 LLM，时间/计数双重触发，折叠旧的 compactable 工具结果。
 * <p>
 * 触发条件（满足任一）：
 * <ul>
 *   <li>时间触发: 最近 assistant 消息与上一条 assistant 消息间隔 ≥ gapThresholdMinutes</li>
 *   <li>计数触发: compactable 工具结果数量 ≥ compactableThreshold</li>
 * </ul>
 * <p>
 * compactable = 工具状态为 COMPLETED 的结果块
 * <p>
 * 处理逻辑：
 * <ol>
 *   <li>检查触发条件是否满足</li>
 *   <li>从旧到新收集 compactable 工具结果</li>
 *   <li>保留最近 keepCompactable 条不折叠</li>
 *   <li>对其余的，将长结果替换为 "[工具名 完成: 前100字摘要...]"</li>
 *   <li>计算节省的 token</li>
 * </ol>
 */
public class L3MicroCompact {

    private static final int SUMMARY_MAX_CHARS = 100;

    private final CompactionConfig.MicroConfig config;

    public L3MicroCompact(CompactionConfig.MicroConfig config) {
        this.config = config;
    }

    /**
     * 执行微压缩，返回压缩结果。
     *
     * @param messages           原始消息列表
     * @param currentTokenCount  当前 token 使用量
     * @param modelTokenLimit    模型 token 上限
     * @return 微压缩结果
     */
    public L3MicroCompactResult compact(List<ChatMessage> messages, int currentTokenCount, int modelTokenLimit) {
        return compact(messages, currentTokenCount, modelTokenLimit, false);
    }

    /**
     * @param skipCountTrigger L2 已裁剪时跳过计数触发，避免对同批工具结果重复折叠
     */
    public L3MicroCompactResult compact(List<ChatMessage> messages, int currentTokenCount,
                                        int modelTokenLimit, boolean skipCountTrigger) {
        if (messages == null || messages.isEmpty()) {
            return new L3MicroCompactResult(messages, 0, 0, false);
        }

        boolean timeTriggered = isTimeTriggered(messages);
        boolean countTriggered = !skipCountTrigger && isCountTriggered(messages);

        if (!timeTriggered && !countTriggered) {
            return new L3MicroCompactResult(messages, 0, 0, false);
        }

        FoldResult foldResult = doFold(messages);
        boolean shouldProceedToL4 = (currentTokenCount - foldResult.tokensSaved) > modelTokenLimit;

        return new L3MicroCompactResult(foldResult.compactedMessages,
                foldResult.tokensSaved, foldResult.foldedCount, shouldProceedToL4);
    }

    // ===== 触发条件检测 =====

    private boolean isTimeTriggered(List<ChatMessage> messages) {
        long lastTime = 0;
        long prevTime = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg.getInfo() != null
                    && msg.getInfo().getType() == MessageInfo.MessageType.ASSISTANT
                    && msg.getInfo().getCreatedAt() != null) {
                if (lastTime == 0) {
                    lastTime = msg.getInfo().getCreatedAt();
                } else if (prevTime == 0) {
                    prevTime = msg.getInfo().getCreatedAt();
                    break;
                }
            }
        }
        if (lastTime == 0 || prevTime == 0) return false;
        long gapMinutes = (lastTime - prevTime) / 60_000L;
        return gapMinutes >= config.getGapThresholdMinutes();
    }

    private boolean isCountTriggered(List<ChatMessage> messages) {
        int count = countCompactableTools(messages);
        return count >= config.getCompactableThreshold();
    }

    private int countCompactableTools(List<ChatMessage> messages) {
        int count = 0;
        for (ChatMessage msg : messages) {
            if (msg.getParts() == null) continue;
            for (MessagePart part : msg.getParts()) {
                if (isCompactableToolPart(part)) count++;
            }
        }
        return count;
    }

    private boolean isCompactableToolPart(MessagePart part) {
        if (part.getType() != MsgPartType.TOOL) return false;
        if (part.getState() == null) return false;
        if (part.getState().getStatus() != ToolState.ToolStatus.COMPLETED) return false;
        if (part.getState().getOutput() == null || part.getState().getOutput().isEmpty()) return false;
        return true;
    }

    // ===== 折叠操作 =====

    private FoldResult doFold(List<ChatMessage> messages) {
        List<ToolPosition> positions = collectCompactablePositions(messages);
        if (positions.size() <= config.getKeepCompactable()) {
            return new FoldResult(messages, 0, 0);
        }

        int keepCount = config.getKeepCompactable();
        int foldCount = positions.size() - keepCount;
        List<ToolPosition> toFold = positions.subList(0, foldCount);

        long savedChars = 0;
        int foldedNum = 0;
        List<ChatMessage> result = new ArrayList<>(messages.size());

        for (int msgIdx = 0; msgIdx < messages.size(); msgIdx++) {
            ChatMessage msg = messages.get(msgIdx);
            boolean hasFoldablePart = false;
            for (ToolPosition tp : toFold) {
                if (tp.msgIndex == msgIdx) { hasFoldablePart = true; break; }
            }
            if (!hasFoldablePart) { result.add(msg); continue; }

            List<MessagePart> newParts = new ArrayList<>(msg.getParts().size());
            for (int partIdx = 0; partIdx < msg.getParts().size(); partIdx++) {
                MessagePart part = msg.getParts().get(partIdx);
                boolean shouldFold = false;
                for (ToolPosition tp : toFold) {
                    if (tp.msgIndex == msgIdx && tp.partIndex == partIdx) { shouldFold = true; break; }
                }
                if (shouldFold) {
                    String toolName = part.getTool() != null ? part.getTool() : "unknown";
                    String originalOutput = part.getState().getOutput();
                    String summary = buildSummary(toolName, originalOutput);
                    savedChars += originalOutput.length() - summary.length();
                    foldedNum++;
                    ToolState newState = cloneToolStateWithOutput(part.getState(), summary);
                    MessagePart newPart = clonePartWithState(part, newState);
                    newParts.add(newPart);
                } else {
                    newParts.add(part);
                }
            }
            result.add(new ChatMessage(msg.getInfo(), newParts));
        }

        int savedTokens = estimateTokens(savedChars);
        return new FoldResult(result, savedTokens, foldedNum);
    }

    private String buildSummary(String toolName, String output) {
        String preview;
        if (output.length() <= SUMMARY_MAX_CHARS) { preview = output; }
        else { preview = output.substring(0, SUMMARY_MAX_CHARS); }
        return "[" + toolName + " 完成: " + preview + "...]";
    }

    private List<ToolPosition> collectCompactablePositions(List<ChatMessage> messages) {
        List<ToolPosition> positions = new ArrayList<>();
        for (int msgIdx = 0; msgIdx < messages.size(); msgIdx++) {
            ChatMessage msg = messages.get(msgIdx);
            if (msg.getParts() == null) continue;
            for (int partIdx = 0; partIdx < msg.getParts().size(); partIdx++) {
                MessagePart part = msg.getParts().get(partIdx);
                if (isCompactableToolPart(part)) positions.add(new ToolPosition(msgIdx, partIdx));
            }
        }
        return positions;
    }

    private int estimateTokens(long savedChars) {
        return L0TokenEstimatorV2.estimateCharsAsTokens(savedChars);
    }

    private ToolState cloneToolStateWithOutput(ToolState original, String newOutput) {
        return ToolState.builder()
                .status(original.getStatus())
                .input(original.getInput())
                .raw(original.getRaw())
                .output(newOutput)
                .title(original.getTitle())
                .metadata(original.getMetadata())
                .error(original.getError())
                .startTime(original.getStartTime())
                .endTime(original.getEndTime())
                .build();
    }

    private MessagePart clonePartWithState(MessagePart original, ToolState newState) {
        return MessagePart.builder()
                .type(original.getType())
                .id(original.getId())
                .sessionID(original.getSessionID())
                .messageID(original.getMessageID())
                .text(original.getText())
                .synthetic(original.getSynthetic())
                .ignored(original.getIgnored())
                .callID(original.getCallID())
                .tool(original.getTool())
                .state(newState)
                .metadata(original.getMetadata())
                .reasoning(original.getReasoning())
                .reasoningId(original.getReasoningId())
                .reason(original.getReason())
                .snapshot(original.getSnapshot())
                .cost(original.getCost())
                .tokens(original.getTokens())
                .hash(original.getHash())
                .files(original.getFiles())
                .attempt(original.getAttempt())
                .agentName(original.getAgentName())
                .startTime(original.getStartTime())
                .endTime(original.getEndTime())
                .build();
    }

    private static class ToolPosition {
        final int msgIndex;
        final int partIndex;
        ToolPosition(int msgIndex, int partIndex) { this.msgIndex = msgIndex; this.partIndex = partIndex; }
    }

    private static class FoldResult {
        final List<ChatMessage> compactedMessages;
        final int tokensSaved;
        final int foldedCount;
        FoldResult(List<ChatMessage> compactedMessages, int tokensSaved, int foldedCount) {
            this.compactedMessages = compactedMessages;
            this.tokensSaved = tokensSaved;
            this.foldedCount = foldedCount;
        }
    }
}