package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * L1 工具预算处理器 — 检查工具结果是否超限，超限则截断至 maxResultRatio。
 * <p>
 * 处理逻辑：
 *   1. 遍历所有消息的工具结果 part
 *   2. 对超过 maxResultChars 的结果做截断
 *   3. 受 protectedTools 保护的工具不截断
 */
public class L1ToolBudgetHandler {

    private static final Logger log = LoggerFactory.getLogger(L1ToolBudgetHandler.class);

    private static final String TRUNCATION_SUFFIX_TEMPLATE =
            "\n[...tool result truncated, original %d chars, kept %d chars...]";

    /**
     * 执行工具预算截断。
     *
     * @param messages 原始消息列表
     * @param config   压缩配置
     * @return 截断后的消息列表
     */
    public List<ChatMessage> execute(List<ChatMessage> messages, CompactionConfig config) {
        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(null);
        return execute(messages, config, modelTokenLimit);
    }

    /**
     * 执行工具预算截断（按模型窗口比例判定触发）。
     *
     * @param modelTokenLimit 模型 token 上限，用于计算 maxResultRatio 对应的字符红线
     */
    public List<ChatMessage> execute(List<ChatMessage> messages, CompactionConfig config, int modelTokenLimit) {
        if (messages == null || messages.isEmpty()) {
            return messages != null ? messages : new ArrayList<>();
        }
        if (config == null) {
            return new ArrayList<>(messages);
        }

        CompactionConfig.ToolBudgetConfig budgetConfig = config.getToolBudget();
        int maxResultChars = budgetConfig.getMaxResultChars();
        double maxResultRatio = budgetConfig.getMaxResultRatio();
        Set<String> protectedTools = budgetConfig.getProtectedTools();
        // maxResultRatio 语义：单工具结果占模型窗口的最大比例；约 4 字符/token
        int maxAllowedByRatio = (int) (modelTokenLimit * maxResultRatio * 4);
        int maxAllowedChars = Math.min(maxResultChars, Math.max(1, maxAllowedByRatio));

        List<ChatMessage> result = new ArrayList<>(messages.size());
        for (ChatMessage msg : messages) {
            if (msg.getParts() == null) {
                result.add(msg);
                continue;
            }

            List<MessagePart> newParts = new ArrayList<>(msg.getParts().size());
            boolean modified = false;

            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                    String toolName = part.getTool();
                    if (toolName != null && protectedTools.contains(toolName)) {
                        newParts.add(part);
                        continue;
                    }

                    String output = part.getState().getOutput();
                    if (output != null && output.length() > maxAllowedChars) {
                        int truncatedLen = maxAllowedChars;
                        String truncated = output.substring(0, truncatedLen)
                                + String.format(TRUNCATION_SUFFIX_TEMPLATE, output.length(), truncatedLen);

                        ToolState newState = ToolState.builder()
                                .status(part.getState().getStatus())
                                .input(part.getState().getInput())
                                .raw(part.getState().getRaw())
                                .output(truncated)
                                .title(part.getState().getTitle())
                                .metadata(part.getState().getMetadata())
                                .error(part.getState().getError())
                                .startTime(part.getState().getStartTime())
                                .endTime(part.getState().getEndTime())
                                .build();

                        MessagePart newPart = MessagePart.builder()
                                .type(part.getType())
                                .id(part.getId())
                                .sessionID(part.getSessionID())
                                .messageID(part.getMessageID())
                                .text(part.getText())
                                .synthetic(part.getSynthetic())
                                .ignored(part.getIgnored())
                                .callID(part.getCallID())
                                .tool(part.getTool())
                                .state(newState)
                                .metadata(part.getMetadata())
                                .reasoning(part.getReasoning())
                                .reasoningId(part.getReasoningId())
                                .reason(part.getReason())
                                .snapshot(part.getSnapshot())
                                .cost(part.getCost())
                                .tokens(part.getTokens())
                                .hash(part.getHash())
                                .files(part.getFiles())
                                .attempt(part.getAttempt())
                                .agentName(part.getAgentName())
                                .startTime(part.getStartTime())
                                .endTime(part.getEndTime())
                                .build();

                        newParts.add(newPart);
                        modified = true;

                        log.debug("[L1] 截断工具结果: tool={}, originalLen={}, truncatedLen={}",
                                toolName, output.length(), truncatedLen);
                    } else {
                        newParts.add(part);
                    }
                } else {
                    newParts.add(part);
                }
            }

            if (modified) {
                result.add(new ChatMessage(msg.getInfo(), newParts));
            } else {
                result.add(msg);
            }
        }

        return result;
    }
}