package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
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
 * L2 逐条截断 — 不消耗 LLM 调用。
 * <p>
 * 对单条消息中的工具结果进行软裁剪或硬清除：
 * <ul>
 *   <li>硬清除(≥hardTrimThreshold): 工具结果占消息比例≥50%时，直接删除该工具结果块，保留其他块</li>
 *   <li>软裁剪(≥softTrimThreshold): 工具结果占消息比例≥30%时，
 *       保留 head+tail 各 headTailChars 字符，中间插入 "...[已截断，原文 N 字符]"</li>
 *   <li>保护最近 protectedRecent 条 assistant 消息不裁剪</li>
 *   <li>缓存 TTL 内的消息跳过（createdAt 距今 &lt; cacheTtlMinutes）</li>
 *   <li>受保护工具（protectedTools）中的工具结果不被裁剪</li>
 * </ul>
 * <p>
 * standalone 实现，不依赖 Spring。构造函数接收配置。
 */
public class L2SnipCompact {

    private static final Logger log = LoggerFactory.getLogger(L2SnipCompact.class);

    private final CompactionConfig.SnipConfig config;
    private final Set<String> protectedTools;

    /**
     * 构造 L2 逐条截断处理器。
     *
     * @param config           L2 逐条截断配置
     * @param protectedTools   受保护不裁剪的工具名集合（来自 L1 ToolBudgetConfig）
     */
    public L2SnipCompact(CompactionConfig.SnipConfig config, Set<String> protectedTools) {
        this.config = config;
        this.protectedTools = protectedTools != null ? protectedTools : Set.of();
    }

    /**
     * 对消息列表执行逐条截断，返回截断结果（不修改原始列表）。
     *
     * @param messages           原始消息列表
     * @param currentTokenCount  当前 token 使用量
     * @param modelTokenLimit    模型 token 上限
     * @return 截断结果，包含压缩后的消息列表、节省的 token 数、截断条数、是否需要继续 L3
     */
    public L2SnipResult compact(List<ChatMessage> messages, int currentTokenCount, int modelTokenLimit) {
        if (messages == null || messages.isEmpty()) {
            return new L2SnipResult(messages, 0, 0, false);
        }

        // 收集需要保护的最近 assistant 消息索引
        List<Integer> protectedIndices = findProtectedAssistantIndices(messages);

        int tokensSaved = 0;
        int snippedCount = 0;
        List<ChatMessage> result = new ArrayList<>(messages.size());

        for (int i = 0; i < messages.size(); i++) {
            ChatMessage msg = messages.get(i);

            // 判断是否跳过裁剪
            if (shouldSkip(msg, i, protectedIndices)) {
                result.add(msg);
                continue;
            }

            // 计算工具结果占比（排除受保护工具）
            double ratio = toolResultRatio(msg);

            if (ratio >= config.getHardTrimThreshold()) {
                // 硬清除：直接删除工具结果块
                SnipEntry entry = hardTrim(msg);
                log.debug("[L2] 硬清除: msgIdx={}, ratio={}, toolCharsRemoved={}",
                        i, String.format("%.2f", ratio), entry.tokensSaved);
                result.add(entry.compactedMessage);
                tokensSaved += entry.tokensSaved;
                snippedCount++;
            } else if (ratio >= config.getSoftTrimThreshold()) {
                // 软裁剪：保留 head+tail
                SnipEntry entry = softTrim(msg);
                log.debug("[L2] 软裁剪: msgIdx={}, ratio={}, tokensSaved={}",
                        i, String.format("%.2f", ratio), entry.tokensSaved);
                result.add(entry.compactedMessage);
                tokensSaved += entry.tokensSaved;
                snippedCount++;
            } else {
                // 占比低于阈值，不裁剪
                result.add(msg);
            }
        }

        // 判断是否需要继续到 L3：截断后仍超限
        boolean shouldProceedToL3 = (currentTokenCount - tokensSaved) > modelTokenLimit;

        if (snippedCount > 0) {
            log.debug("[L2] 逐条截断完成: snipped={}条, tokensSaved={}, proceedToL3={}",
                    snippedCount, tokensSaved, shouldProceedToL3);
        }

        return new L2SnipResult(result, tokensSaved, snippedCount, shouldProceedToL3);
    }

    // ===== 内部辅助 =====

    /**
     * 查找需要保护的最近 assistant 消息索引（从末尾向前数 protectedRecent 条）。
     */
    private List<Integer> findProtectedAssistantIndices(List<ChatMessage> messages) {
        List<Integer> indices = new ArrayList<>();
        int count = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg.getInfo() != null
                    && msg.getInfo().getType() == MessageInfo.MessageType.ASSISTANT) {
                indices.add(i);
                count++;
                if (count >= config.getProtectedRecent()) {
                    break;
                }
            }
        }
        return indices;
    }

    /**
     * 判断一条消息是否跳过裁剪。
     * 跳过条件：
     * 1. info 为 null
     * 2. 是最近 protectedRecent 条 assistant 消息之一
     * 3. 缓存 TTL 保护期内
     */
    private boolean shouldSkip(ChatMessage msg, int msgIndex, List<Integer> protectedIndices) {
        if (msg.getInfo() == null) {
            return true;
        }
        if (protectedIndices.contains(msgIndex)) {
            return true;
        }
        if (isCacheProtected(msg)) {
            return true;
        }
        return false;
    }

    /**
     * 计算一条消息中工具结果的字符占比（排除受保护工具）。
     * 占比 = 工具结果字符数 / 消息总字符数。
     */
    private double toolResultRatio(ChatMessage msg) {
        if (msg.getParts() == null || msg.getParts().isEmpty()) {
            return 0.0;
        }

        long totalChars = 0;
        long toolChars = 0;

        for (MessagePart part : msg.getParts()) {
            // 累加文本字符数
            if (part.getText() != null) {
                totalChars += part.getText().length();
            }

            // 累加工具结果字符数
            if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                String toolName = part.getTool();
                // 受保护工具不计入工具字符数
                if (toolName != null && protectedTools.contains(toolName)) {
                    if (part.getState().getOutput() != null) {
                        totalChars += part.getState().getOutput().length();
                    }
                    continue;
                }

                if (part.getState().getOutput() != null) {
                    long outputLen = part.getState().getOutput().length();
                    toolChars += outputLen;
                    totalChars += outputLen;
                }
            }
        }

        if (totalChars == 0) {
            return 0.0;
        }
        return (double) toolChars / totalChars;
    }

    /**
     * 硬清除：工具结果替换为头部片段 + 清除标记，不再整块删除。
     * <p>
     * 保真度评估（docs/testcase/records/20260612-压缩管道真实模型评估.md）表明：
     * 整块删除导致工具输出内的事实（配置值/日志数据）100% 丢失，
     * 而保留头部片段（L3 同款策略）可几乎无损保留关键事实。
     * 受保护工具的结果不裁剪。
     */
    private SnipEntry hardTrim(ChatMessage msg) {
        int keepChars = config.getHardTrimKeepChars();
        long savedChars = 0;
        List<MessagePart> newParts = new ArrayList<>();

        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                String toolName = part.getTool();
                // 受保护工具不裁剪
                if (toolName != null && protectedTools.contains(toolName)) {
                    newParts.add(part);
                    continue;
                }
                String output = part.getState().getOutput();
                if (output != null && output.length() > keepChars) {
                    String head = output.substring(0, keepChars);
                    String trimmed = head + "\n[已清除，原文 " + output.length() + " 字符]";
                    savedChars += output.length() - trimmed.length();
                    ToolState newState = cloneToolStateWithOutput(part.getState(), trimmed);
                    newParts.add(clonePartWithState(part, newState));
                } else {
                    newParts.add(part);
                }
            } else {
                // 非工具结果部分保留
                newParts.add(part);
            }
        }

        int savedTokens = estimateTokens(savedChars);
        return new SnipEntry(new ChatMessage(msg.getInfo(), newParts), savedTokens);
    }

    /**
     * 软裁剪：保留 head+tail 各 headTailChars 字符，中间插入截断标记。
     * 受保护工具的结果不裁剪。
     */
    private SnipEntry softTrim(ChatMessage msg) {
        int headTail = config.getHeadTailChars();
        long savedChars = 0;
        List<MessagePart> newParts = new ArrayList<>();

        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                String toolName = part.getTool();
                // 受保护工具不裁剪
                if (toolName != null && protectedTools.contains(toolName)) {
                    newParts.add(part);
                    continue;
                }

                String output = part.getState().getOutput();
                if (output != null && output.length() > 2 * headTail) {
                    // 截断工具输出，保留 head + tail
                    String head = output.substring(0, headTail);
                    String tail = output.substring(output.length() - headTail);
                    int originalLen = output.length();
                    String trimmedOutput = head + "\n...[已截断，原文 " + originalLen + " 字符]\n" + tail;

                    savedChars += originalLen - trimmedOutput.length();

                    ToolState newState = cloneToolStateWithOutput(part.getState(), trimmedOutput);
                    MessagePart newPart = clonePartWithState(part, newState);
                    newParts.add(newPart);
                } else {
                    // output 不够长，不需要软裁剪
                    newParts.add(part);
                }
            } else {
                // 非工具结果部分保留
                newParts.add(part);
            }
        }

        int savedTokens = estimateTokens(savedChars);
        return new SnipEntry(new ChatMessage(msg.getInfo(), newParts), savedTokens);
    }

    /**
     * 判断消息是否在缓存 TTL 保护期内。
     */
    private boolean isCacheProtected(ChatMessage msg) {
        if (msg.getInfo() == null || msg.getInfo().getCreatedAt() == null) {
            return false;
        }
        long createdAt = msg.getInfo().getCreatedAt();
        long now = System.currentTimeMillis();
        long ageMinutes = (now - createdAt) / 60_000L;
        return ageMinutes < config.getCacheTtlMinutes();
    }

    /**
     * 粗略估算节省的 token 数：字符数 × 换算比例。
     */
    private int estimateTokens(long savedChars) {
        return L0TokenEstimatorV2.estimateCharsAsTokens(savedChars);
    }

    /**
     * 深拷贝 ToolState，仅替换 output 字段。
     */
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

    /**
     * 深拷贝 MessagePart，仅替换 state 字段。
     */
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

    /**
     * 一次截断操作的中间记录（压缩后的消息 + 节省的 token）。
     */
    private static class SnipEntry {
        final ChatMessage compactedMessage;
        final int tokensSaved;

        SnipEntry(ChatMessage compactedMessage, int tokensSaved) {
            this.compactedMessage = compactedMessage;
            this.tokensSaved = tokensSaved;
        }
    }

    // ===== 结果类 =====

    /**
     * L2 逐条截断结果 — 包含压缩后的消息列表、节省的 token 数、截断条数、是否需要继续到 L3。
     */
    public static class L2SnipResult {
        private final List<ChatMessage> compactedMessages;
        private final int tokensSaved;
        private final int snippedCount;
        private final boolean shouldProceedToL3;

        public L2SnipResult(List<ChatMessage> compactedMessages, int tokensSaved,
                          int snippedCount, boolean shouldProceedToL3) {
            this.compactedMessages = compactedMessages;
            this.tokensSaved = tokensSaved;
            this.snippedCount = snippedCount;
            this.shouldProceedToL3 = shouldProceedToL3;
        }

        /** 获取压缩后的消息列表 */
        public List<ChatMessage> getCompactedMessages() { return compactedMessages; }

        /** 获取节省的 token 数 */
        public int getTokensSaved() { return tokensSaved; }

        /** 获取被截断的消息条数 */
        public int getSnippedCount() { return snippedCount; }

        /** 是否需要继续到 L3（截断后仍超限） */
        public boolean shouldProceedToL3() { return shouldProceedToL3; }
    }
}