package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.ErrorClassification;
import com.winning.ihs.agentrt.chat.compact.ErrorClassifier;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.plugin.PhaseRunResult;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionCoordinator;
import com.winning.ihs.agentrt.chat.plugin.TurnPhase;
import com.winning.ihs.agentrt.chat.handler.AfterLoopHandler;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.handler.RetryHandler;
import com.winning.ihs.agentrt.chat.handler.StreamDispatch;
import com.winning.ihs.agentrt.chat.handler.DispatchResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;


/**
 * 会话处理器 — 对应 TS session/prompt/one/SessionProcessor.ts 1:1。
 *
 * 领域守卫通过 {@link TurnExtensionCoordinator} 注册扩展接入，核心类仅保留推理循环骨架。
 */
public class SessionProcessor {

    private static final Logger log = LoggerFactory.getLogger(SessionProcessor.class);

    public static AfterLoopResult process(SessionProcessInput input) {
        ProcessorContext ctx = input.ctx;
        List<Message> aiMessages = input.aiMessages;
        List<ToolCallback> toolCallbacks = input.toolCallbacks;
        ChatModel chatModel = input.chatModel;
        String modelId = input.modelId;
        String sessionId = input.sessionId;

        StreamDispatch streamDispatch = new StreamDispatch();
        String userText = latestUserText(sessionId);
        String agentName = ctx.getAssistantMessage().getInfo().getAgent();
        TurnExtensionCoordinator.runPreflight(ctx, input, agentName, userText);

        while (true) {
            try {
                ctx.resetForNextIteration();

                ToolCallingChatOptions chatOptions = ToolCallingChatOptions.builder()
                        .toolCallbacks(toolCallbacks)
                        .internalToolExecutionEnabled(false)
                        .model(modelId)
                        .build();

                List<Message> iterationMessages = new ArrayList<>(aiMessages);
                iterationMessages.addAll(MessageConverter.toToolResultMessages(ctx.getAssistantMessage()));
                if (ctx.getNudgeMessage() != null) {
                    iterationMessages.add(ctx.getNudgeMessage());
                }

                Prompt prompt = new Prompt(iterationMessages, chatOptions);

                ctx.setLlmRequestStartedAt(System.currentTimeMillis());
                Flux<ChatResponse> flux = chatModel.stream(prompt);
                int chunkTimeoutMs = AgentRTProp.INSTANCE.getStability().getStreamChunkTimeout();
                flux = flux.timeout(Duration.ofMillis(chunkTimeoutMs));

                DispatchResult dispatchResult = streamDispatch.dispatch(flux, ctx);

                if (MainLoopRunner.isAbortRequested(sessionId)) {
                    AbortControl.logAbort(sessionId, "after_stream");
                    ctx.getAssistantMessage().getInfo().setFinish("aborted");
                    return AfterLoopHandler.run(ctx);
                }

                if (dispatchResult.hasToolCalls()) {
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        AbortControl.logAbort(sessionId, "before_tool_calls");
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    boolean suspended = ToolCallExecutor.executeToolCalls(
                            dispatchResult.toolCallParts(), ctx, toolCallbacks, sessionId);
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        AbortControl.logAbort(sessionId, "after_tool_calls");
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    if (suspended) {
                        ctx.setSuspended(true);
                        return AfterLoopResult.SUSPEND;
                    }

                    PhaseRunResult afterTools = TurnExtensionCoordinator.runPhase(
                            TurnPhase.AFTER_TOOL_CALLS, ctx, input, agentName, userText);
                    if (afterTools instanceof PhaseRunResult.Done done) {
                        return done.result();
                    }
                    if (afterTools instanceof PhaseRunResult.Retry) {
                        continue;
                    }

                    if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
                        try {
                            List<ChatMessage> currentMsgs =
                                    CompactService.INSTANCE.getLLMMessages(sessionId);
                            boolean overflow = CompactBridge.INSTANCE.isOverflow(
                                    sessionId, currentMsgs, modelId, null, EntryPoint.POST_CHECK);
                            if (overflow) {
                                log.warn("[POST_CHECK] Overflow detected after tool execution, "
                                        + "session={}, running compaction pipeline", sessionId);
                                PipelineResult postResult = CompactBridge.INSTANCE.runPipeline(
                                        sessionId, currentMsgs, modelId, EntryPoint.POST_CHECK);
                                if (postResult != null && !postResult.isFatal()) {
                                    log.info("[POST_CHECK] Context compressed successfully, session={}", sessionId);
                                    ctx.resetForNextIteration();
                                    aiMessages = rebuildAiMessagesAfterCompaction(aiMessages, sessionId, ctx);
                                } else {
                                    log.warn("[POST_CHECK] Context compression failed, session={}", sessionId);
                                }
                            }
                        } catch (Exception postCheckEx) {
                            log.warn("[POST_CHECK] Error during overflow check: {}", postCheckEx.getMessage());
                        }
                    }

                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        AbortControl.logAbort(sessionId, "after_post_check");
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    continue;
                }

                PhaseRunResult beforeEnd = TurnExtensionCoordinator.runPhase(
                        TurnPhase.BEFORE_END_TURN, ctx, input, agentName, userText);
                if (beforeEnd instanceof PhaseRunResult.Done done) {
                    return done.result();
                }
                if (beforeEnd instanceof PhaseRunResult.Retry) {
                    continue;
                }

                ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                return AfterLoopHandler.run(ctx);

            } catch (Exception e) {
                if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
                    String errMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
                    ErrorClassification cls = ErrorClassifier.classify(errMsg);
                    if (cls == ErrorClassification.PTL) {
                        log.warn("PTL error detected in session {}, routing to L5 emergency", sessionId);
                        List<ChatMessage> currentMsgs = CompactService.INSTANCE.getLLMMessages(sessionId);
                        PipelineResult result = CompactBridge.INSTANCE.runPipeline(
                                sessionId, currentMsgs, modelId, EntryPoint.PTL_ERROR);
                        if (result != null && !result.isFatal()) {
                            ctx.resetForNextIteration();
                            aiMessages = rebuildAiMessagesAfterCompaction(aiMessages, sessionId, ctx);
                            continue;
                        }
                        log.warn("PTL L5 emergency failed for session {}, falling back to RetryHandler", sessionId);
                    }
                }
                boolean shouldContinue = RetryHandler.handle(e, ctx);
                if (!shouldContinue) {
                    return AfterLoopHandler.run(ctx);
                }
            }
        }
    }

    private static List<Message> rebuildAiMessagesAfterCompaction(List<Message> oldAiMessages,
                                                                  String sessionId,
                                                                  ProcessorContext ctx) {
        List<Message> rebuilt = new ArrayList<>();
        for (Message m : oldAiMessages) {
            if (m instanceof SystemMessage) {
                rebuilt.add(m);
            }
        }
        List<ChatMessage> compacted = CompactService.INSTANCE.getLLMMessages(sessionId);
        String currentAssistantId = ctx.getAssistantMessage() != null
                && ctx.getAssistantMessage().getInfo() != null
                ? ctx.getAssistantMessage().getInfo().getId() : null;
        List<ChatMessage> conversation = new ArrayList<>(compacted.size());
        for (ChatMessage cm : compacted) {
            if (currentAssistantId != null && cm.getInfo() != null
                    && currentAssistantId.equals(cm.getInfo().getId())) {
                continue;
            }
            conversation.add(cm);
        }
        rebuilt.addAll(MessageConverter.toModelMessages(conversation));
        log.info("[Compact] aiMessages rebuilt after compaction: session={}, {} -> {} msgs",
                sessionId, oldAiMessages.size(), rebuilt.size());
        return rebuilt;
    }

    private static String latestUserText(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo().getMessageType() != ChatMsgType.USER) {
                continue;
            }
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                    return part.getText();
                }
            }
            return "";
        }
        return "";
    }
}
