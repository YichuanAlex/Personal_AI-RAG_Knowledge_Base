package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.ErrorClassification;
import com.winning.ihs.agentrt.chat.compact.ErrorClassifier;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.handler.AfterLoopHandler;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.handler.RetryHandler;
import com.winning.ihs.agentrt.chat.handler.StreamDispatch;
import com.winning.ihs.agentrt.chat.handler.DispatchResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.chat.orchestrate.PlanExitCoordinator;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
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
 * 工具调用执行已分离到 ToolCallExecutor。
 * 执行期 nudge 和批量执行逻辑已移除——前端编排器驱动 todo 状态推进。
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

                Flux<ChatResponse> flux = chatModel.stream(prompt);
                int chunkTimeoutMs = AgentRTProp.INSTANCE.getStability().getStreamChunkTimeout();
                flux = flux.timeout(Duration.ofMillis(chunkTimeoutMs));

                DispatchResult dispatchResult = streamDispatch.dispatch(flux, ctx);

                if (MainLoopRunner.isAbortRequested(sessionId)) {
                    ctx.getAssistantMessage().getInfo().setFinish("aborted");
                    return AfterLoopHandler.run(ctx);
                }

                if (dispatchResult.hasToolCalls()) {
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    boolean suspended = ToolCallExecutor.executeToolCalls(
                            dispatchResult.toolCallParts(), ctx, toolCallbacks, sessionId);
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    // 工具轮次结束后继续主循环：不在此处写 tool-calls，避免 SSE 在仍 busy 时
                    // 以 tool-calls 终态误导前端编排器；终态由下一轮 stream 的 StepFinishHandler 写入。
                    if (suspended) {
                        ctx.setSuspended(true);
                        return AfterLoopResult.SUSPEND;
                    }
                    String currentAgent = ctx.getAssistantMessage().getInfo().getAgent();
                    // build + 自动执行意图：todo_add 成功后立即收束，由 OrchestratorAutoStart 在 prompt.complete 后启动，
                    // 避免模型在同一轮口头宣称“全部已完成”。
                    if (!PlanTurnGuard.isPlanAgent(currentAgent)
                            && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())
                            && !TodoTurnGuard.hasSuccessfulOrchestratorStart(ctx.getAssistantMessage())
                            && ExecutionIntent.getUnconsumedAutoIntent(sessionId) != null) {
                        appendAutoExecuteHandoffTextIfMissing(ctx);
                        ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                        return AfterLoopHandler.run(ctx);
                    }
                    // 手动进入 Plan（无 originAgent）时，todo_add 成功后应立即收束本轮并等待用户下一步，
                    // 避免模型在同一轮反复追加 todo_add 导致“规划停不下来”。
                    if (PlanTurnGuard.isPlanAgent(currentAgent)
                            && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())) {
                        String rememberedOriginAgent = PlanTransitionStore.peekOriginAgent(sessionId);
                        boolean enteredViaPlanEnter = rememberedOriginAgent != null && !rememberedOriginAgent.isBlank();
                        if (!enteredViaPlanEnter) {
                            appendPlanTodoSummaryTextIfMissing(ctx);
                            ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                            return AfterLoopHandler.run(ctx);
                        }
                    }

                    // POST_CHECK: 工具执行后主动检测上下文是否溢出，
                    // 在下一轮 LLM 调用前预防性压缩，避免 400 Bad Request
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
                                    // 压缩结果已写入 CompactService，必须重建本轮 aiMessages，
                                    // 否则后续迭代仍发送压缩前的旧上下文，压缩对当次推理无效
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
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopHandler.run(ctx);
                    }
                    continue;
                }

                // Plan 模式：禁止以纯文本长文收束，必须 todo_add 待办列表
                String agentName = ctx.getAssistantMessage().getInfo().getAgent();
                String userText = latestUserText(sessionId);
                String rememberedOriginAgent = PlanTransitionStore.peekOriginAgent(sessionId);
                boolean enteredViaPlanEnter = rememberedOriginAgent != null && !rememberedOriginAgent.isBlank();
                if (PlanTurnGuard.isPlanAgent(agentName)
                        && PlanTurnGuard.shouldNudgeForTodoWrite(
                        sessionId, agentName, userText, ctx.getAssistantMessage(), ctx.isSuspended(),
                        ctx.getPlanTodoNudgeCount())) {
                    String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
                    ctx.incrementPlanTodoNudgeCount();
                    ctx.setNudgeMessage(new SystemMessage(PlanTurnGuard.todoDeliverableReminder(lang)));
                    continue;
                }
                if (enteredViaPlanEnter
                        && PlanTurnGuard.isPlanAgent(agentName)
                        && !PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())
                        && !PlanTurnGuard.isConversationalOnly(userText)
                        && PlanTurnGuard.applyPlanEnterTodoFallback(sessionId)) {
                    String enterRequest = PlanTransitionStore.peekEnterRequest(sessionId);
                    log.info("Plan enter todo fallback wrote todos for session {}", sessionId);
                    if (PlanTurnGuard.isExplicitPlanExitRequest(enterRequest)
                            && PlanExitCoordinator.prepareAutoExit(sessionId)) {
                        log.info("Plan enter todo fallback auto plan_exit prepared for session {}", sessionId);
                        ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                        return AfterLoopHandler.run(ctx);
                    }
                    String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
                    ctx.setNudgeMessage(new SystemMessage(
                            PlanTurnGuard.planExitAfterTodoReminder(lang, enterRequest)));
                    continue;
                }
                if (PlanTurnGuard.isPlanAgent(agentName)
                        && !PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())
                        && !PlanTurnGuard.isConversationalOnly(userText)
                        && PlanTurnGuard.applyTodoGenerationFallback(sessionId, userText)) {
                    log.info("Plan todo generation fallback wrote todos for session {}", sessionId);
                    appendPlanTodoSummaryTextIfMissing(ctx);
                    ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                    return AfterLoopHandler.run(ctx);
                }

                ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                return AfterLoopHandler.run(ctx);

            } catch (Exception e) {
                // PTL 错误优先拦截：路由到压缩管道 L5 紧急降级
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
                            // 同 POST_CHECK：重建 aiMessages，确保重试时发送压缩后的上下文
                            aiMessages = rebuildAiMessagesAfterCompaction(aiMessages, sessionId, ctx);
                            continue; // 压缩成功，重试 LLM 调用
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

    /**
     * 压缩完成后重建本轮 AI 消息列表。
     * <p>
     * 保留原列表中的 system 消息（系统提示段 / 记忆预加载 / 周期提醒），
     * 对话部分整体替换为 CompactService 压缩后的 LLM 视图（compactMessages + 新原始消息），
     * 并排除当前进行中的 assistant 消息——它的工具结果由每轮迭代经
     * MessageConverter.toToolResultMessages(ctx.getAssistantMessage()) 单独追加，避免重复。
     */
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

    /**
     * 仅在本轮没有任何文本回复时，为 plan todo_add 结果补一条简短说明，
     * 避免前端因隐藏 todo_add 卡片后出现“会话区空白”。
     */
    private static void appendAutoExecuteHandoffTextIfMissing(ProcessorContext ctx) {
        if (ctx == null || ctx.getAssistantMessage() == null) return;
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        if (parts != null) {
            for (MessagePart part : parts) {
                if (part != null
                        && part.getType() == MsgPartType.TEXT
                        && part.getText() != null
                        && !part.getText().isBlank()) {
                    return;
                }
            }
        }

        String sessionId = ctx.getAssistantMessage().getInfo().getSessionId();
        String messageId = ctx.getAssistantMessage().getInfo().getId();
        MessagePart summary = MessagePart.textPart(
                Identifier.ascending("part"),
                sessionId,
                messageId,
                "已创建待办，编排器将自动逐步执行。"
        );
        MessageService.INSTANCE.updatePart(summary);
        ctx.emitPartUpdated(summary, null);
        ctx.getAssistantMessage().getParts().add(summary);
    }

    private static void appendPlanTodoSummaryTextIfMissing(ProcessorContext ctx) {
        if (ctx == null || ctx.getAssistantMessage() == null) return;
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        if (parts != null) {
            for (MessagePart part : parts) {
                if (part != null
                        && part.getType() == MsgPartType.TEXT
                        && part.getText() != null
                        && !part.getText().isBlank()) {
                    return;
                }
            }
        }

        String sessionId = ctx.getAssistantMessage().getInfo().getSessionId();
        String messageId = ctx.getAssistantMessage().getInfo().getId();
        MessagePart summary = MessagePart.textPart(
                Identifier.ascending("part"),
                sessionId,
                messageId,
                "已创建待办列表，请在待办面板中确认并继续执行。"
        );
        MessageService.INSTANCE.updatePart(summary);
        ctx.emitPartUpdated(summary, null);
        ctx.getAssistantMessage().getParts().add(summary);
    }
}