package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.chat.input.CompactionTaskInput;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.OverflowCreateInput;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.*;;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Compaction execution — mirrors TS LoopCompaction.ts 1:1.
 *
 * TS LoopCompaction.runCompactionTask(input):
 * 1. Call SessionCompaction.process(input) — LLM generates summary
 * 2. Clear memoryFlushedSessions
 * 3. Return "stop" if loop should break, else continue
 *
 * TS LoopCompaction.runOverflowFlushAndCreate(input):
 * 1. If config.compaction.memoryFlush.enabled and session not yet flushed:
 *    a. Insert synthetic user message prompting model to flush memories
 *    b. Run flush LLM turn for memory writing
 * 2. Call SessionCompaction.create({ auto: true })
 */
public class LoopCompact {

    private static final Logger log =
            LoggerFactory.getLogger(LoopCompact.class);

    /**
     * Run a compaction task — mirrors TS LoopCompaction.runCompactionTask(input).
     * Uses LLM to generate a conversation summary, creates summary message in session.
     *
     * @param input RunCompactionTaskInput with session, messages, task info
     * @return CompactionResult: STOP or CONTINUE
     */
    public static CompactResult runCompactionTask(CompactionTaskInput input) {
        String sessionId = input.sessionID;
        List<ChatMessage> msgs = input.msgs;
        MessagePart task = input.task;

        log.info("Running compaction for session {}", sessionId);

        ChatModel compactionChatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
        String compactionModelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        String compactionProviderId = AgentRTProp.INSTANCE.getEnabledProviders().stream()
                .findFirst().orElse("wxp-dashscope");

        String compactPrompt = "Provide a detailed summary of our conversation above. " +
                "Focus on: key decisions, important facts, current progress, and what remains to be done.";

        List<org.springframework.ai.chat.messages.Message> aiMessages = MessageConverter.toModelMessages(msgs);
        aiMessages.add(new org.springframework.ai.chat.messages.UserMessage(compactPrompt));

        try {
            ChatResponse response = compactionChatModel.call(new Prompt(aiMessages));
            String summary = response.getResult().getOutput().getText();

            // Create summary assistant message
            ChatMessage summaryMsg = MessageCreate.createAssistantMessage(sessionId, compactionModelId, compactionProviderId);
            summaryMsg.getInfo().setFinish("compaction");
            summaryMsg.getInfo().setSummary(true);
            summaryMsg.getParts().add(MessagePart.textPart(
                    "part_" + System.nanoTime(), sessionId, summaryMsg.getInfo().getId(), summary));
            MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
            List<ChatMessage> sessionMsgs = MessageService.INSTANCE.getMessages(sessionId);
            sessionMsgs.add(summaryMsg);

            AgentRTProp props = AgentRTProp.INSTANCE;
            boolean isAuto = props.getCompaction().isAuto();
            if (task.getMetadata() instanceof Map) {
                Map<String, Object> meta = (Map<String, Object>) task.getMetadata();
                if (meta.get("auto") instanceof Boolean b && b) isAuto = true;
            }
            if (isAuto) {
                ChatMessage continueMsg = MessageCreate.createUserMessage(sessionId, "Continue if you have next steps");
                continueMsg.getParts().get(0).setSynthetic(true);
                sessionMsgs.add(continueMsg);
            }

            return CompactResult.CONTINUE;

        } catch (Exception e) {
            log.error("Compaction error for session {}: {}", sessionId, e.getMessage());
            return CompactResult.STOP;
        }
    }

    /**
     * [Memory Flush 已废弃] 5 层压缩管道(L0-L5)已覆盖长期记忆保存场景，memory flush 不再需要。
     * 保留方法签名供旧调用方兼容，方法体已注释。
     *
     * 原逻辑：当 config.compaction.memoryFlush.enabled 且 session 未 flush 过时，
     * 插入 synthetic user message 提示模型调用 memory_append 写入长期记忆，
     * 然后运行一次 LLM turn 执行记忆写入。
     *
     * @param input                  溢出创建输入
     * @param memoryFlushedSessions  已 flush 的会话集合
     */
    public static void runMemoryFlushOnly(OverflowCreateInput input,
                                           Set<String> memoryFlushedSessions) {
        // [Memory Flush 已废弃] 方法体已注释，保留签名避免编译错误
        // String sessionId = input.sessionID;
        // AgentRTProp props = AgentRTProp.INSTANCE;
        //
        // if (props.getCompaction().getMemoryFlush().isEnabled() &&
        //     !memoryFlushedSessions.contains(sessionId)) {
        //     try {
        //         String flushPrompt = "上下文即将被压缩，请将重要信息用 memory_append 写入记忆。";
        //         ChatMessage flushUserMsg = MessageCreate.createUserMessage(sessionId, flushPrompt);
        //         flushUserMsg.getParts().get(0).setSynthetic(true);
        //         MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        //         List<ChatMessage> sessionMsgs = MessageService.INSTANCE.getMessages(sessionId);
        //         sessionMsgs.add(flushUserMsg);
        //
        //         // Run a turn for memory flush
        //         RunMainTurnInput flushTurnInput = new RunMainTurnInput(sessionId);
        //         flushTurnInput.step = 0;
        //         flushTurnInput.lastUser = flushUserMsg.getInfo();
        //         flushTurnInput.lastFinished = input.lastFinished;
        //         flushTurnInput.msgs = input.msgs;
        //         flushTurnInput.modelID = input.modelID;
        //         flushTurnInput.providerID = input.providerID;
        //         flushTurnInput.agentName = effectiveAgent(sessionId);
        //
        //         LoopTurn.runMainTurn(flushTurnInput);
        //         memoryFlushedSessions.add(sessionId);
        //         log.info("Memory flush completed for session {}", sessionId);
        //     } catch (Exception e) {
        //         log.warn("Memory flush failed for session {}: {}", sessionId, e.getMessage());
        //     }
        // }
        log.debug("runMemoryFlushOnly called but skipped (memory flush deprecated, use 5-layer pipeline)");
    }

    /**
     * Run overflow flush and create compaction task — mirrors TS LoopCompaction.runOverflowFlushAndCreate(input).
     *
     * If memory flush is enabled and session hasn't been flushed yet:
     * 1. Insert synthetic user message prompting the model to flush memories
     * 2. Run a full LLM turn via LoopTurn.runMainTurn()
     * After flush: always call SessionCompaction.createCompactionTask().
     *
     * @param input RunOverflowFlushAndCreateInput with session, messages, model info
     */
    public static void runOverflowFlushAndCreate(OverflowCreateInput input,
                                                 Set<String> memoryFlushedSessions) {
        // [Memory Flush 已废弃] 5 层压缩管道已覆盖长期记忆保存，跳过 memory flush
        // runMemoryFlushOnly(input, memoryFlushedSessions);
        SessionCompaction.INSTANCE.createCompactionTask(input.sessionID);
    }

    private static String effectiveAgent(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            if (msgs.get(i).getInfo().getMessageType() == ChatMsgType.USER &&
                msgs.get(i).getInfo().getAgent() != null) {
                return msgs.get(i).getInfo().getAgent();
            }
        }
        return AgentRTProp.INSTANCE.getDefaultAgent();
    }
}