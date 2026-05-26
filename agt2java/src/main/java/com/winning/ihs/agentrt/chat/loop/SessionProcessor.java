package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.handler.AfterLoopHandler;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.handler.RetryHandler;
import com.winning.ihs.agentrt.chat.handler.StreamDispatch;
import com.winning.ihs.agentrt.chat.handler.DispatchResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.plan.PlanTurnGuard;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.content.TodoExecutionTracker;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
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
 */
public class SessionProcessor {

    private static final Logger log = LoggerFactory.getLogger(SessionProcessor.class);

    /**
     * 处理 LLM 流 — 对应 TS SessionProcessor.process(streamInput)。
     */
    public static AfterLoopResult process(SessionProcessInput input) {
        ProcessorContext ctx = input.ctx;
        List<Message> aiMessages = input.aiMessages;
        List<ToolCallback> toolCallbacks = input.toolCallbacks;
        ChatModel chatModel = input.chatModel;
        String modelId = input.modelId;
        String sessionId = input.sessionId;

        StreamDispatch streamDispatch = new StreamDispatch();

        // 处理 LLM 流式响应
        while (true) {
            try {
                ctx.resetForNextIteration(); // 重置上下文状态

                // 构建工具调用选项
                ToolCallingChatOptions chatOptions = ToolCallingChatOptions.builder()
                        .toolCallbacks(toolCallbacks)
                        .internalToolExecutionEnabled(false) // 禁用内部自动执行，由我们手动处理
                        .model(modelId)
                        .build();

                // 追加本轮的工具结果消息
                List<Message> iterationMessages = new ArrayList<>(aiMessages);
                iterationMessages.addAll(MessageConverter.toToolResultMessages(ctx.getAssistantMessage()));
                // 合入轮次间传递的 nudge 提醒（仅一条，避免累积）
                if (ctx.getNudgeMessage() != null) {
                    iterationMessages.add(ctx.getNudgeMessage());
                }

                Prompt prompt = new Prompt(iterationMessages, chatOptions); // 构建 Prompt

                // 获取流式响应
                Flux<ChatResponse> flux = chatModel.stream(prompt);
                int chunkTimeoutMs = AgentRTProp.INSTANCE.getStability().getStreamChunkTimeout(); // 流 chunk 超时时间
                flux = flux.timeout(Duration.ofMillis(chunkTimeoutMs)); // 设置超时

                // 分发流式响应
                DispatchResult dispatchResult = streamDispatch.dispatch(flux, ctx);

                if (MainLoopRunner.isAbortRequested(sessionId)) {
                    ctx.getAssistantMessage().getInfo().setFinish("aborted");
                    return AfterLoopResult.STOP;
                }

                // 如果有工具调用，执行工具后继续循环
                if (dispatchResult.hasToolCalls()) {
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopResult.STOP;
                    }
                    boolean suspended = ToolCallExecutor.executeToolCalls(
                            dispatchResult.toolCallParts(), ctx, toolCallbacks, sessionId);
                    if (MainLoopRunner.isAbortRequested(sessionId)) {
                        ctx.getAssistantMessage().getInfo().setFinish("aborted");
                        return AfterLoopResult.STOP;
                    }
                    ctx.getAssistantMessage().getInfo().setFinish("tool-calls");
                    if (SessionTodo.isExecutingTodos(sessionId)) {
                        TodoExecutionTracker.onAssistantToolIteration(sessionId, ctx.getAssistantMessage());
                    }
                    if (suspended) {
                        // __suspend 检测：agent turn 立即挂起，不再调用 LLM
                        // 对齐 TS ToolResultHandler：ctx.suspended=true → AfterLoopHandler 返回 SUSPEND → MainLoop break
                        ctx.setSuspended(true);
                        return AfterLoopResult.SUSPEND;
                    }
                    String agentAfterTools = ctx.getAssistantMessage().getInfo().getAgent();
                    if (SessionTodo.isExecutingTodos(sessionId)
                            && PlanTurnGuard.allTodosCompleted(sessionId)) {
                        AfterLoopResult batchDone = finishBatchExecutionIfReady(
                                ctx, sessionId);
                        if (batchDone != null) {
                            return batchDone;
                        }
                        continue;
                    }
                    // 非 Plan 智能体 todo_add 成功 → 注入自动执行推动语，阻止 LLM 只创建不执行
                    if (!PlanTurnGuard.isPlanAgent(agentAfterTools)
                            && !SessionTodo.isExecutingTodos(sessionId)
                            && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())
                            && PlanTurnGuard.shouldNudgeForAutoExecute(agentAfterTools, false, ctx.getAutoExecuteNudgeCount())) {
                        ctx.incrementAutoExecuteNudgeCount();
                        log.warn("Auto-execute nudge #{} (tool-calls path) for session {}",
                                ctx.getAutoExecuteNudgeCount(), sessionId);
                        ctx.setNudgeMessage(new UserMessage(PlanTurnGuard.autoExecuteReminder(AgentRTProp.INSTANCE.getLanguage())));
                    }
                    // Plan 智能体 todo_add 成功 → 计划已交付，结束本轮（避免反复调用 todo_add 死循环）
                    if (PlanTurnGuard.isPlanAgent(agentAfterTools)
                            && !SessionTodo.isExecutingTodos(sessionId)
                            && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())) {
                        log.info("Plan agent todo_add completed, ending turn for session {}", sessionId);
                        ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                        return AfterLoopHandler.run(ctx);
                    }
                    continue;
                }

                // Plan 模式：禁止以纯文本长文收束，必须 todo_add 待办列表
                String agentName = ctx.getAssistantMessage().getInfo().getAgent();
                String userText = latestUserText(sessionId);
                if (PlanTurnGuard.shouldNudgeForTodoWrite(
                        agentName, userText, ctx.getAssistantMessage(), ctx.isSuspended(),
                        ctx.getPlanTodoNudgeCount())) {
                    ctx.incrementPlanTodoNudgeCount();
                    ctx.setNudgeMessage(new UserMessage(PlanTurnGuard.todoDeliverableReminder(AgentRTProp.INSTANCE.getLanguage())));
                    continue;
                }

                if (SessionTodo.isExecutingTodos(sessionId)) {
                    AfterLoopResult batchDone = finishBatchExecutionIfReady(
                            ctx, sessionId);
                    if (batchDone != null) {
                        return batchDone;
                    }
                    continue;
                }

                // 非 Plan 模式：todo_add 后 LLM 输出纯文本未执行 → 再次推动自动执行
                if (!PlanTurnGuard.isPlanAgent(agentName)
                        && !SessionTodo.isExecutingTodos(sessionId)
                        && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.getAssistantMessage())
                        && !PlanTurnGuard.hasStartedExecution(ctx.getAssistantMessage())
                        && PlanTurnGuard.shouldNudgeForAutoExecute(agentName, ctx.isSuspended(), ctx.getAutoExecuteNudgeCount())) {
                    ctx.incrementAutoExecuteNudgeCount();
                    log.warn("Auto-execute nudge #{} for session {} — LLM output text without executing todos",
                            ctx.getAutoExecuteNudgeCount(), sessionId);
                    ctx.setNudgeMessage(new UserMessage(PlanTurnGuard.autoExecuteReminder(AgentRTProp.INSTANCE.getLanguage())));
                    continue;
                }

                // 无工具调用，标记为 end-turn 并运行 AfterLoopHandler
                ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                return AfterLoopHandler.run(ctx);

            } catch (Exception e) {
                boolean shouldContinue = RetryHandler.handle(e, ctx);
                if (!shouldContinue) {
                    return AfterLoopHandler.run(ctx);
                }
            }
        }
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
     * 批量执行全部待办完成后的收束逻辑：
     * - 报告正文不足时注入提醒并继续推理（避免 todo_add 后立即 end-turn 导致报告截断）
     * - 报告已充分或提醒次数用尽时 end-turn
     */
    private static AfterLoopResult finishBatchExecutionIfReady(
            ProcessorContext ctx,
            String sessionId) {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        boolean allDone = PlanTurnGuard.allTodosCompleted(sessionId);

        if (!allDone) {
            if (ctx.getFinalReportNudgeCount() >= PlanTurnGuard.maxFinalReportNudges()) {
                trimTrailingAuxiliaryParts(ctx.getAssistantMessage().getParts());
                ctx.getAssistantMessage().getInfo().setFinish("end-turn");
                log.warn("Batch execution ending with incomplete todos for session {} after nudge limit",
                        sessionId);
                return AfterLoopHandler.run(ctx);
            }
            ctx.incrementFinalReportNudgeCount();
            log.info("Batch execution todo continuation nudge #{} for session {}",
                    ctx.getFinalReportNudgeCount(), sessionId);
            String reminder = PlanTurnGuard.continueBatchExecutionReminder(lang);
            ctx.setNudgeMessage(new UserMessage(reminder));
            return null;
        }

        if (PlanTurnGuard.shouldNudgeForFinalReport(
                ctx.getAssistantMessage(), ctx.getFinalReportNudgeCount())) {
            ctx.incrementFinalReportNudgeCount();
            log.info("Final report nudge #{} for session {} (longest text={} chars)",
                    ctx.getFinalReportNudgeCount(), sessionId,
                    PlanTurnGuard.longestTextPartLength(ctx.getAssistantMessage()));
            String reminder = PlanTurnGuard.finalReportReminder(lang);
            ctx.setNudgeMessage(new UserMessage(reminder));
            return null;
        }
        trimTrailingAuxiliaryParts(ctx.getAssistantMessage().getParts());
        ctx.getAssistantMessage().getInfo().setFinish("end-turn");
        log.info("Batch execution completed with final report for session {}", sessionId);
        return AfterLoopHandler.run(ctx);
    }

    /** 执行收束时移除末尾未完成的 step-start / 空 reasoning，避免对话框底部残留思考过程 */
    private static void trimTrailingAuxiliaryParts(List<MessagePart> parts) {
        if (parts == null || parts.isEmpty()) {
            return;
        }
        while (!parts.isEmpty()) {
            MessagePart last = parts.get(parts.size() - 1);
            if (last.getType() == MsgPartType.STEP_START) {
                parts.remove(parts.size() - 1);
                continue;
            }
            if (last.getType() == MsgPartType.REASONING) {
                String text = last.getText();
                if (text == null || text.isBlank()) {
                    text = last.getReasoning();
                }
                if (text == null || text.isBlank()) {
                    parts.remove(parts.size() - 1);
                    continue;
                }
            }
            break;
        }
    }
}