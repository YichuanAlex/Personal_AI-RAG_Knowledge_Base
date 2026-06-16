package com.winning.ihs.agentrt.chat.extend;

import com.winning.ihs.agentrt.chat.plugin.TurnContext;
import com.winning.ihs.agentrt.chat.plugin.TurnExtension;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionResult;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionSupport;
import com.winning.ihs.agentrt.chat.plugin.TurnPhase;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.loop.PlanTurnGuard;
import com.winning.ihs.agentrt.chat.orchest.PlanExitCoordinator;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.EnumSet;
import java.util.Set;

/** Plan 模式轮次扩展 */
public final class PlanTurnExtension implements TurnExtension {

    private static final String KEY_PLAN_NUDGE = "plan.todoNudgeCount";

    @Override
    public String id() {
        return "plan";
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public Set<TurnPhase> phases() {
        return EnumSet.of(TurnPhase.BEFORE_END_TURN, TurnPhase.POST_TURN);
    }

    @Override
    public boolean supports(TurnContext ctx) {
        String agent = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        return PlanTurnGuard.isPlanAgent(agent != null ? agent : ctx.agentName());
    }

    @Override
    public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
        if (ctx.isSuspended() || ctx.afterLoopResult() == AfterLoopResult.SUSPEND) {
            return TurnExtensionResult.pass();
        }
        return switch (phase) {
            case BEFORE_END_TURN -> onBeforeEndTurn(ctx);
            case POST_TURN -> onPostTurn(ctx);
            default -> TurnExtensionResult.pass();
        };
    }

    private TurnExtensionResult onBeforeEndTurn(TurnContext ctx) {
        String agentName = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        ChatMessage assistant = ctx.processorCtx().getAssistantMessage();
        String userText = ctx.userText();

        if (PlanTurnGuard.shouldNudgeForTodoWrite(
                ctx.sessionId(), agentName, userText, assistant, ctx.isSuspended(),
                ctx.processorCtx().getPlanTodoNudgeCount())) {
            ctx.processorCtx().incrementPlanTodoNudgeCount();
            return TurnExtensionResult.retry(
                    new SystemMessage(PlanTurnGuard.todoDeliverableReminder(ctx.lang())),
                    "plan missing todo_add");
        }

        if (ctx.enteredViaPlanEnter()
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && !PlanTurnGuard.isConversationalOnly(userText)
                && PlanTurnGuard.applyPlanEnterTodoFallback(ctx.sessionId())) {
            String enterRequest = ctx.effectivePlanUserText();
            if (PlanTurnGuard.isExplicitPlanExitRequest(enterRequest)
                    && PlanExitCoordinator.prepareAutoExit(ctx.sessionId())) {
                return TurnExtensionResult.complete("plan enter todo fallback + auto plan_exit");
            }
            return TurnExtensionResult.retry(
                    new SystemMessage(PlanTurnGuard.planExitAfterTodoReminder(ctx.lang(), enterRequest)),
                    "plan enter todo fallback");
        }

        if (!PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && !PlanTurnGuard.isConversationalOnly(userText)
                && PlanTurnGuard.applyTodoGenerationFallback(ctx.sessionId(), userText)) {
            TurnExtensionSupport.appendTextIfMissing(ctx, "已创建待办列表，请在待办面板中确认并继续执行。");
            return TurnExtensionResult.complete("plan todo generation fallback");
        }

        return TurnExtensionResult.pass();
    }

    private TurnExtensionResult onPostTurn(TurnContext ctx) {
        String planAgentKey = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        if (planAgentKey == null) {
            planAgentKey = ctx.agentName();
        }
        ChatMessage assistant = ctx.processorCtx().getAssistantMessage();
        String effectivePlanUserText = ctx.effectivePlanUserText();

        if (!PlanTurnGuard.isConversationalOnly(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && PlanTurnGuard.isExplicitTodoWriteRequest(effectivePlanUserText)
                && PlanTurnGuard.needsExplicitTodoWriteFallback(ctx.sessionId(), effectivePlanUserText)
                && PlanTurnGuard.applyExplicitTodoWriteFallback(ctx.sessionId(), effectivePlanUserText)) {
            return TurnExtensionResult.complete("plan explicit todo_write fallback");
        }

        if (ctx.enteredViaPlanEnter()
                && !PlanTurnGuard.isConversationalOnly(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && PlanTurnGuard.applyPlanEnterTodoFallback(ctx.sessionId())) {
            if (PlanTurnGuard.isExplicitPlanExitRequest(effectivePlanUserText)
                    && PlanExitCoordinator.prepareAutoExit(ctx.sessionId())) {
                return TurnExtensionResult.complete("plan enter fallback post-turn");
            }
            ctx.clearFinish();
            return TurnExtensionResult.reprocess(
                    new UserMessage(PlanTurnGuard.planExitAfterTodoReminder(ctx.lang(), effectivePlanUserText)),
                    "plan enter fallback reprocess");
        }

        if (!PlanTurnGuard.isConversationalOnly(ctx.userText())
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && PlanTurnGuard.isExplicitTodoWriteRequest(ctx.userText())
                && PlanTurnGuard.needsExplicitTodoWriteFallback(ctx.sessionId(), ctx.userText())
                && PlanTurnGuard.applyExplicitTodoWriteFallback(ctx.sessionId(), ctx.userText())) {
            return TurnExtensionResult.complete("plan explicit todo_write fallback (user text)");
        }

        if (!PlanTurnGuard.isConversationalOnly(ctx.userText())
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && PlanTurnGuard.applyTodoGenerationFallback(ctx.sessionId(), ctx.userText())) {
            return TurnExtensionResult.complete("plan todo generation fallback post-turn");
        }

        if (!PlanTurnGuard.isConversationalOnly(ctx.userText())
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && PlanTurnGuard.shouldNudgeForTodoWrite(
                        ctx.sessionId(), planAgentKey, ctx.userText(), assistant, ctx.isSuspended(),
                        ctx.nudgeCount(KEY_PLAN_NUDGE))) {
            ctx.incrementNudgeCount(KEY_PLAN_NUDGE);
            ctx.clearFinish();
            return TurnExtensionResult.reprocess(
                    new UserMessage(PlanTurnGuard.todoDeliverableReminder(ctx.lang())),
                    "plan todo nudge post-turn");
        }

        if (ctx.enteredViaPlanEnter()
                && PlanTurnGuard.isExplicitPlanExitRequest(effectivePlanUserText)
                && !PlanTurnGuard.hasSuccessfulPlanExit(assistant)
                && PlanTurnGuard.hasPendingTodos(ctx.sessionId())
                && PlanExitCoordinator.prepareAutoExit(ctx.sessionId())) {
            return TurnExtensionResult.complete("plan explicit plan_exit fallback");
        }

        return TurnExtensionResult.pass();
    }
}
