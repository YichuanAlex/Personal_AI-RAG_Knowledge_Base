package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.chat.orchestrate.PlanExitCoordinator;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import org.springframework.ai.chat.messages.UserMessage;

/**
 * 轮次守卫 — Plan nudge 与 Todo nudge 两大守卫逻辑，
 * 防止模型遗漏 todo_add 或过早声称批量完成。
 */
public class TurnGuardRunner {
    private static final Logger log = LoggerFactory.getLogger(TurnGuardRunner.class);

    /** 守卫执行结果 */
    public record GuardResult(AfterLoopResult afterLoopResult) {}

    /** 运行 Plan nudge + Todo nudge，返回最终的 AfterLoopResult */
    public static GuardResult runNudges(String sessionId, String agentName,
                                         ChatMessage assistantMessage,
                                         ProcessorContext ctx,
                                         AfterLoopResult currentResult,
                                         SessionProcessInput processInput,
                                         String userText) {
        AfterLoopResult result = currentResult;

        // Plan explicit todo_write fallback / nudge
        String planAgentKey = assistantMessage.getInfo().getAgent() != null
                ? assistantMessage.getInfo().getAgent() : agentName;
        String rememberedOriginAgent = PlanTransitionStore.peekOriginAgent(sessionId);
        boolean enteredViaPlanEnter = rememberedOriginAgent != null && !rememberedOriginAgent.isBlank();
        String planEnterRequest = enteredViaPlanEnter ? PlanTransitionStore.peekEnterRequest(sessionId) : null;
        String effectivePlanUserText = planEnterRequest != null && !planEnterRequest.isBlank()
                ? planEnterRequest : userText;

        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && PlanTurnGuard.isExplicitTodoWriteRequest(effectivePlanUserText)
                && PlanTurnGuard.needsExplicitTodoWriteFallback(sessionId, effectivePlanUserText)) {
            if (PlanTurnGuard.applyExplicitTodoWriteFallback(sessionId, effectivePlanUserText)) {
                log.info("Plan explicit todo_write fallback completed for session {}", sessionId);
                assistantMessage.getInfo().setFinish("end-turn");
                return new GuardResult(AfterLoopResult.CONTINUE);
            }
        }
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && enteredViaPlanEnter
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && PlanTurnGuard.applyPlanEnterTodoFallback(sessionId)) {
            log.info("Plan enter todo fallback completed for session {}", sessionId);
            if (PlanTurnGuard.isExplicitPlanExitRequest(effectivePlanUserText)
                    && PlanExitCoordinator.prepareAutoExit(sessionId)) {
                log.info("Plan enter todo fallback auto plan_exit prepared for session {}", sessionId);
                assistantMessage.getInfo().setFinish("end-turn");
                return new GuardResult(AfterLoopResult.CONTINUE);
            }
            String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
            ctx.setNudgeMessage(new UserMessage(
                    PlanTurnGuard.planExitAfterTodoReminder(lang, effectivePlanUserText)));
            assistantMessage.getInfo().setFinish(null);
            result = SessionProcessor.process(processInput);
            return new GuardResult(result);
        }
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(userText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && PlanTurnGuard.isExplicitTodoWriteRequest(userText)
                && PlanTurnGuard.needsExplicitTodoWriteFallback(sessionId, userText)) {
            if (PlanTurnGuard.applyExplicitTodoWriteFallback(sessionId, userText)) {
                log.info("Plan explicit todo_write fallback completed for session {}", sessionId);
                assistantMessage.getInfo().setFinish("end-turn");
                return new GuardResult(AfterLoopResult.CONTINUE);
            }
        }
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(userText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && PlanTurnGuard.applyTodoGenerationFallback(sessionId, userText)) {
            log.info("Plan todo generation fallback completed for session {}", sessionId);
            assistantMessage.getInfo().setFinish("end-turn");
            return new GuardResult(AfterLoopResult.CONTINUE);
        }
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(userText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && PlanTurnGuard.shouldNudgeForTodoWrite(
                        sessionId, planAgentKey, userText, assistantMessage, ctx.isSuspended(),
                        ctx.getPlanTodoNudgeCount())) {
            String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
            log.info("Plan turn missing todo_add for session {}, running one finalize pass (nudgeCount={})",
                    sessionId, ctx.getPlanTodoNudgeCount());
            ctx.incrementPlanTodoNudgeCount();
            ctx.setNudgeMessage(new UserMessage(PlanTurnGuard.todoDeliverableReminder(lang)));
            assistantMessage.getInfo().setFinish(null);
            result = SessionProcessor.process(processInput);
        }

        // Plan explicit plan_exit fallback（plan_enter 链：待办已写好但未调 plan_exit）
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && enteredViaPlanEnter
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && PlanTurnGuard.isExplicitPlanExitRequest(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulPlanExit(assistantMessage)
                && PlanTurnGuard.hasPendingTodos(sessionId)) {
            if (PlanExitCoordinator.prepareAutoExit(sessionId)) {
                log.info("Plan explicit plan_exit fallback prepared for session {}", sessionId);
                assistantMessage.getInfo().setFinish("end-turn");
                return new GuardResult(AfterLoopResult.CONTINUE);
            }
        }

        // Todo execution nudge
        String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
        if (!TodoTurnGuard.isTodoExecutionPrompt(userText)
                && TodoTurnGuard.shouldTrimPostHandoffHallucination(sessionId, userText, assistantMessage)) {
            log.info("Trimming post-orchestrator handoff hallucination for session {}", sessionId);
            TodoTurnGuard.trimPostHandoffHallucinatedText(assistantMessage);
        }

        TodoTurnGuard.ExecutionPrompt executionPrompt = TodoTurnGuard.parseExecutionPrompt(userText);
        if (executionPrompt != null
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && TodoTurnGuard.shouldNudgeForPrematureBatchCompletion(
                        sessionId, userText, assistantMessage, ctx.isSuspended(), ctx.getTodoExecutionNudgeCount())) {
            log.info("Todo execution turn claimed batch completion prematurely for session {}, nudgeCount={}",
                    sessionId, ctx.getTodoExecutionNudgeCount());
            ctx.incrementTodoExecutionNudgeCount();
            ctx.setNudgeMessage(new UserMessage(
                    TodoTurnGuard.prematureBatchCompletionReminder(lang, executionPrompt)));
            assistantMessage.getInfo().setFinish(null);
            result = SessionProcessor.process(processInput);
        }

        // Todo completion safety net
        if (executionPrompt != null
                && !ctx.isSuspended()
                && TodoTurnGuard.isSuccessfulExecutionFinish(assistantMessage.getInfo().getFinish(), ctx.isSuspended())
                && executionPrompt.todoContent() != null
                && !executionPrompt.todoContent().isBlank()) {
            SessionTodo.UpdateResult completion = TodoTurnGuard.tryCompleteMatchingInProgressTodo(
                    sessionId, executionPrompt.todoContent());
            if (completion.isOk()) {
                log.info("Todo execution end-turn safety net marked in_progress todo completed for session {}",
                        sessionId);
            } else if (!"no in_progress todo".equals(completion.getError())
                    && !"in_progress content mismatch".equals(completion.getError())) {
                log.warn("Todo execution end-turn safety net skipped for session {}: {}",
                        sessionId, completion.getError());
            }
        }

        return new GuardResult(result);
    }
}