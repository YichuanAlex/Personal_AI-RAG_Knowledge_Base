package com.winning.ihs.agentrt.chat.extend;

import com.winning.ihs.agentrt.chat.plugin.TurnContext;
import com.winning.ihs.agentrt.chat.plugin.TurnExtension;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionResult;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionSupport;
import com.winning.ihs.agentrt.chat.plugin.TurnPhase;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.core.gurad.PlanTurnGuard;
import com.winning.ihs.agentrt.chat.loop.TodoCreationIntent;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.EnumSet;
import java.util.Set;

/** Todo 执行轮次扩展 */
public final class TodoTurnExtension implements TurnExtension {

    private static final String KEY_EXEC_NUDGE = "todo.executionNudgeCount";

    @Override
    public String id() {
        return "todo";
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public Set<TurnPhase> phases() {
        return EnumSet.of(TurnPhase.AFTER_TOOL_CALLS, TurnPhase.POST_TURN);
    }

    @Override
    public boolean supports(TurnContext ctx) {
        if (TodoTurnGuard.isTodoExecutionPrompt(ctx.userText())) {
            return true;
        }
        if (ExecutionIntent.getUnconsumedAutoIntent(ctx.sessionId()) != null) {
            return true;
        }
        String agent = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        if (!PlanTurnGuard.isPlanAgent(agent)
                && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.processorCtx().getAssistantMessage())) {
            return true;
        }
        return PlanTurnGuard.isPlanAgent(agent)
                && PlanTurnGuard.hasSuccessfulTodoWrite(ctx.processorCtx().getAssistantMessage());
    }

    @Override
    public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
        if (ctx.isSuspended() || ctx.afterLoopResult() == AfterLoopResult.SUSPEND) {
            return TurnExtensionResult.pass();
        }
        return switch (phase) {
            case AFTER_TOOL_CALLS -> onAfterToolCalls(ctx);
            case POST_TURN -> onPostTurn(ctx);
            default -> TurnExtensionResult.pass();
        };
    }

    private TurnExtensionResult onAfterToolCalls(TurnContext ctx) {
        String currentAgent = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        var assistant = ctx.processorCtx().getAssistantMessage();

        if (!PlanTurnGuard.isPlanAgent(currentAgent)
                && PlanTurnGuard.hasSuccessfulTodoWrite(assistant)
                && !TodoTurnGuard.hasSuccessfulOrchestratorStart(assistant)) {
            ExecutionIntent.Info intent = ExecutionIntent.getUnconsumedAutoIntent(ctx.sessionId());
            if (intent != null && intent.isAutoExecute()) {
                TurnExtensionSupport.appendTextIfMissing(ctx, "已创建待办，编排器将自动逐步执行。");
                return TurnExtensionResult.complete("todo auto execute handoff");
            }
            if (TodoCreationIntent.isUserExplicitTodoCreationRequest(ctx.userText())) {
                TurnExtensionSupport.appendTextIfMissing(ctx, "已创建待办列表，请在待办面板中确认并继续执行。");
                return TurnExtensionResult.complete("user explicit todo_add finish");
            }
        }

        if (PlanTurnGuard.isPlanAgent(currentAgent)
                && PlanTurnGuard.hasSuccessfulTodoWrite(assistant)) {
            TurnExtensionSupport.appendTextIfMissing(ctx, "已创建待办列表，请在待办面板中确认并继续执行。");
            return TurnExtensionResult.complete("manual plan todo_add finish");
        }

        return TurnExtensionResult.pass();
    }

    private TurnExtensionResult onPostTurn(TurnContext ctx) {
        var assistant = ctx.processorCtx().getAssistantMessage();

        if (!TodoTurnGuard.isTodoExecutionPrompt(ctx.userText())
                && TodoTurnGuard.shouldTrimPostHandoffHallucination(ctx.sessionId(), ctx.userText(), assistant)) {
            TodoTurnGuard.trimPostHandoffHallucinatedText(assistant);
        }

        TodoTurnGuard.ExecutionPrompt executionPrompt = TodoTurnGuard.parseExecutionPrompt(ctx.userText());
        if (executionPrompt != null
                && TodoTurnGuard.shouldNudgeForPrematureBatchCompletion(
                        ctx.sessionId(), ctx.userText(), assistant, ctx.isSuspended(),
                        ctx.nudgeCount(KEY_EXEC_NUDGE))) {
            ctx.incrementNudgeCount(KEY_EXEC_NUDGE);
            ctx.clearFinish();
            return TurnExtensionResult.reprocess(
                    new UserMessage(TodoTurnGuard.prematureBatchCompletionReminder(ctx.lang(), executionPrompt)),
                    "todo premature batch completion");
        }

        if (executionPrompt != null
                && TodoTurnGuard.isSuccessfulExecutionFinish(assistant.getInfo().getFinish(), ctx.isSuspended())
                && executionPrompt.todoContent() != null
                && !executionPrompt.todoContent().isBlank()) {
            SessionTodo.UpdateResult completion = TodoTurnGuard.tryCompleteMatchingInProgressTodo(
                    ctx.sessionId(), executionPrompt.todoContent());
            if (completion.isOk()) {
                return TurnExtensionResult.pass();
            }
        }

        return TurnExtensionResult.pass();
    }
}
