package com.winning.ihs.agentrt.sess.flow;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.base.service.MessageService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;


import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.springframework.stereotype.Component;

/**
 * Context compaction — reduces long conversation history when approaching token limits.
 * Mirrors TS session/action/SessionCompaction.ts.
 */
// 上下文压缩组件，当对话接近令牌上限时缩减历史消息，对应 TS 侧的 SessionCompaction.ts
@Component
public class SessionCompaction {

    // 单例实例，通过 Spring 构造器注入
    public SessionCompaction() { INSTANCE = this; }
    public static volatile SessionCompaction INSTANCE; // 全局单例引用
    private static final Logger log = LoggerFactory.getLogger(SessionCompaction.class); // 日志记录器

    // 受保护的工具名称集合，这些工具的输出不会被裁剪
    private static final Set<String> PRUNE_PROTECTED_TOOLS = Set.of("skill");

    private List<ChatMessage> getMessages(String sessionId) {
        return MessageService.INSTANCE.getMessages(sessionId);
    }

    // ===== 溢出检测 =====

    // 检测会话是否超过令牌限制的 80% 阈值
    public boolean isOverflow(String sessionId, MessageInfo lastFinished, String modelId) {
        int tokenLimit = TokenEstimator.getTokenLimit(modelId);
        List<ChatMessage> msgs = getMessages(sessionId);
        int estimatedTokens = TokenEstimator.estimateTokens(msgs);
        boolean overflow = estimatedTokens > (tokenLimit * 0.8);
        if (overflow) {
            log.info("Overflow detected for session {}: estimated {} tokens > {} limit (80% threshold {})",
                    sessionId, estimatedTokens, tokenLimit, (int)(tokenLimit * 0.8));
        }
        return overflow;
    }

    // 检测给定消息列表是否超过令牌限制的 80% 阈值
    public boolean isOverflowFromMessages(List<ChatMessage> msgs, String modelId) {
        int tokenLimit = TokenEstimator.getTokenLimit(modelId);
        int estimatedTokens = TokenEstimator.estimateTokens(msgs);
        return estimatedTokens > (tokenLimit * 0.8);
    }

    // ===== 裁剪旧工具输出 =====

    // 裁剪旧消息中已完成的工具输出，保留最后 10 条消息，受保护工具的输出不裁剪
    public void prune(String sessionId, List<ChatMessage> msgs) {
        if (!AgentRTProp.INSTANCE.getCompaction().isPrune()) return;

        List<ChatMessage> pruned = new ArrayList<>(msgs);
        int keepThreshold = Math.max(0, pruned.size() - 10);
        for (int i = 0; i < keepThreshold; i++) {
            ChatMessage msg = pruned.get(i);
            List<MessagePart> filteredParts = new ArrayList<>();
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.TOOL && part.getState() != null
                        && part.getState().getStatus() == ToolState.ToolStatus.COMPLETED) {
                    if (PRUNE_PROTECTED_TOOLS.contains(part.getTool())) {
                        filteredParts.add(part);
                        continue;
                    }
                    String truncated = "[tool result pruned - " + part.getTool() + "]";
                    filteredParts.add(MessagePart.builder()
                            .type(MsgPartType.TEXT)
                            .id(part.getId()).text(truncated).synthetic(true).build());
                } else {
                    filteredParts.add(part);
                }
            }
            msg.setParts(filteredParts);
        }
        log.info("Pruned old tool outputs for session {}", sessionId);
    }

    // ===== 压缩任务创建 =====

    // 创建压缩任务，向最近的用户消息追加 COMPACT 分片，若无用户消息则创建合成消息
    public void createCompactionTask(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo().getMessageType() == ChatMsgType.USER) {
                MessagePart compactPart = MessagePart.builder()
                        .type(MsgPartType.COMPACT)
                        .id("part_compact_" + System.nanoTime())
                        .sessionID(sessionId)
                        .messageID(msg.getInfo().getId())
                        .text("compaction required")
                        .metadata(Map.of("auto", AgentRTProp.INSTANCE.getCompaction().isAuto()))
                        .build();
                // 写穿透：落库 COMPACT part + 同步缓存对象（addPart 内部 syncCache）
                MessageService.INSTANCE.addPart(compactPart);
                log.info("Compaction task created for session {}", sessionId);
                return;
            }
        }
        ChatMessage compactMsg = MessageCreate.createUserMessage(sessionId, "Continue");
        compactMsg.getParts().get(0).setSynthetic(true);
        compactMsg.getParts().add(MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id("part_compact_" + System.nanoTime())
                .sessionID(sessionId)
                .messageID(compactMsg.getInfo().getId())
                .text("compaction required")
                .metadata(Map.of("auto", AgentRTProp.INSTANCE.getCompaction().isAuto()))
                .build());
        // 写穿透：整体落库 + 入缓存
        MessageService.INSTANCE.addMessage(sessionId, compactMsg);
        log.info("Synthetic compaction task created for session {}", sessionId);
    }

    // ===== 完整压缩流程 =====

    // 执行完整压缩：将前 70% 的消息生成结构化摘要，保留后 30%，返回压缩结果
    public CompactionResult compact(List<ChatMessage> messages, int maxTokens) {
        log.info("Compacting: {} messages, maxTokens={}", messages.size(), maxTokens);

        int estimatedTokens = TokenEstimator.estimateTokens(messages);
        // 若令牌未超限，返回原始消息不压缩
        if (estimatedTokens <= maxTokens) {
            return new CompactionResult(messages, false);
        }

        // 按 70% 分割点划分：前部分生成摘要，后部分保留
        int splitPoint = Math.max(1, (int)(messages.size() * 0.7));
        List<ChatMessage> toSummarize = messages.subList(0, splitPoint);
        List<ChatMessage> toKeep = messages.subList(splitPoint, messages.size());

        // 生成结构化摘要文本
        String summaryText = SummaryGenerator.generateStructuralSummary(toSummarize);

        // 构建摘要消息并标记为 summary
        ChatMessage summaryMessage = MessageCreate.createAssistantMessage(
                toSummarize.get(0).getInfo().getSessionId(),
                "compaction-model", "compaction-provider");
        summaryMessage.getInfo().setSummary(true);
        summaryMessage.getInfo().setFinish("end-turn");
        summaryMessage.getInfo().setCreatedAt(toSummarize.get(0).getInfo().getCreatedAt());
        summaryMessage.getParts().add(MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_summary_" + System.nanoTime())
                .sessionID(summaryMessage.getInfo().getSessionId())
                .messageID(summaryMessage.getInfo().getId())
                .text(summaryText).synthetic(true).build());

        // 合并摘要消息和保留的后部分消息
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(summaryMessage);
        compacted.addAll(toKeep);

        log.info("Compaction completed: {} original -> {} + summary", messages.size(), compacted.size());
        return new CompactionResult(compacted, true);
    }
}