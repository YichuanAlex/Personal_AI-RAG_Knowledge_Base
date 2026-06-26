package com.winning.ihs.agentrt.chat.service;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.chat.group.GroupOrch;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupQueuedException;
import com.winning.ihs.agentrt.chat.group.GroupRouteDecision;
import com.winning.ihs.agentrt.chat.group.GroupRouteResolver;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.msg.user.UserMessageQueue;
import com.winning.ihs.agentrt.chat.loop.AbortReason;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组绑定会话上的用户 prompt 路由（仅真实用户消息，不含 synthetic-user）。
 *
 * <p>决策顺序（与群组设计 §8 对齐）：
 * <ol>
 *   <li>解析 L1 路由：{@code /讨论}、{@code @direct}、host 中性</li>
 *   <li>busy + {@code @direct} + allowMentionJump → 抢占当前成员 turn</li>
 *   <li>busy 且非抢占 → 入队 {@link UserMessageQueue}，抛出 {@link GroupQueuedException}</li>
 *   <li>显式 {@code @direct} → {@link GroupOrch} 短路（写 user 气泡后按席 dispatch）</li>
 *   <li>host 路径 → 改写 {@link PromptRequestContext#effectiveAgent} 为总管，继续常规 MainLoop</li>
 * </ol>
 *
 * @return 若已短路完成（如 GroupOrch），返回非 null；否则 null 表示继续常规 prompt 流程
 */
final class GroupBoundPromptRouter {

    private static final Logger log = LoggerFactory.getLogger(GroupBoundPromptRouter.class);

    private GroupBoundPromptRouter() {}

    static ChatMessage tryRoute(PromptRequestContext ctx, MainLoopRunner mainLoopRunner) {
        if (!ctx.hasVisibleUserText()) {
            return null;
        }

        releaseGroupBindingIfAgentOutOfScope(ctx.sessionId, ctx.effectiveAgent, ctx.explicitRouting);

        if (!GroupSessionBinder.isGroupConsultationActive(ctx.sessionId)) {
            return null;
        }

        String boundGroup = GroupSessionBinder.getBoundGroup(ctx.sessionId);
        GroupSessionState gdc = GroupSessionState.forSession(ctx.sessionId);
        GroupInfo group = GroupRegistry.get(boundGroup);
        if (group == null) {
            return null;
        }

        GroupRouteDecision routing = GroupRouteResolver.resolve(
                group, ctx.userContent, ctx.explicitRouting, ctx.sessionId);

        applyExecutePhaseIfNeeded(ctx.sessionId, gdc, routing);
        handleBusyState(ctx, mainLoopRunner, gdc, group, routing);
        resumeFromAwaitingUser(gdc, ctx.sessionId);

        ChatMessage groupOrchResult = startGroupOrchIfDirect(ctx, gdc, group, routing);
        if (groupOrchResult != null) {
            return groupOrchResult;
        }

        applyHostCoordinatorAgent(ctx, routing);
        return null;
    }

    /** 用户表达「开始执行」类意图时，会商阶段切到 EXECUTE。 */
    private static void applyExecutePhaseIfNeeded(
            String sessionId, GroupSessionState gdc, GroupRouteDecision routing) {
        if (routing == null || routing.utteranceKind() != UtteranceKind.EXECUTE) {
            return;
        }
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS) {
            return;
        }
        gdc.toExecute();
        log.info("Group session {} switched to EXECUTE by user intent", sessionId);
    }

    /**
     * 会话 busy 时的互斥策略：仅 {@code @direct + mentionJump} 可抢占；
     * 其余（slash、续议、普通文本）一律入队。
     */
    private static void handleBusyState(
            PromptRequestContext ctx,
            MainLoopRunner mainLoopRunner,
            GroupSessionState gdc,
            GroupInfo group,
            GroupRouteDecision routing) {
        if (!shouldQueueUserMessage(ctx.sessionId, gdc)) {
            return;
        }

        boolean isExplicitRouting = routing != null && routing.explicitRouting();
        boolean mentionJump = routing != null && routing.isDirect() && isExplicitRouting
                && group.getDiscussion().getTurnTaking().isAllowMentionJump();

        if (mentionJump) {
            mainLoopRunner.requestAbort(ctx.sessionId, AbortReason.MENTION_JUMP);
            gdc.preemptActiveMemberTurn();
            log.info("Group mention jump preempt session={} seats={}", ctx.sessionId, routing.seatIds());
            return;
        }

        UserMessageQueue.enqueue(ctx.sessionId, ctx.userContent, ctx.explicitRouting);
        throw new GroupQueuedException(UserMessageQueue.depth(ctx.sessionId));
    }

    private static void resumeFromAwaitingUser(GroupSessionState gdc, String sessionId) {
        if (gdc.isAwaitingUser()) {
            gdc.setAwaitingUser(false);
            log.info("Group session {} resumed from awaiting_user by user message", sessionId);
        }
        if (gdc.getPhase() == GroupSessionState.Phase.EXECUTE) {
            gdc.resumeDiscussPhase();
            log.info("Group session {} resumed DISCUSS phase by user message", sessionId);
        }
    }

    /** 显式 {@code mode=direct + seatIds} → GroupOrch，不再走总管 MainLoop。 */
    private static ChatMessage startGroupOrchIfDirect(
            PromptRequestContext ctx,
            GroupSessionState gdc,
            GroupInfo group,
            GroupRouteDecision routing) {
        if (routing == null || !routing.isDirect() || !routing.explicitRouting()) {
            return null;
        }
        if (TodoOrchestrator.forSession(ctx.sessionId).getState() == TodoOrchState.RUNNING) {
            throw new GroupOrch.GroupOrchStartException(
                    "Todo orchestrator is running; cannot start group direct orchestration");
        }

        if (GroupOrch.isRunning(ctx.sessionId)) {
            boolean mentionJump = group.getDiscussion().getTurnTaking().isAllowMentionJump();
            if (mentionJump) {
                GroupOrch.abortRunning(ctx.sessionId, "mention_jump_preempt");
                log.info("GroupOrch mention jump preempt session={} seats={}", ctx.sessionId, routing.seatIds());
            } else if (SessionStateTracker.INSTANCE != null
                    && SessionStateTracker.INSTANCE.isBusy(ctx.sessionId)) {
                UserMessageQueue.enqueue(ctx.sessionId, ctx.userContent, ctx.explicitRouting);
                throw new GroupQueuedException(UserMessageQueue.depth(ctx.sessionId));
            }
        }

        return GroupOrch.start(
                ctx.sessionId, ctx.userContent, group, gdc, routing,
                ctx.explicitRouting, ctx.effectiveModelId);
    }

    /** host 路径（/讨论、续议、中性文本）：后续 MainLoop 由总管 agent 承接。 */
    private static void applyHostCoordinatorAgent(PromptRequestContext ctx, GroupRouteDecision routing) {
        if (routing == null) {
            return;
        }
        GroupSessionState gdc = GroupSessionState.forSession(ctx.sessionId);
        gdc.setLastUtteranceKind(routing.utteranceKind());

        String coordinator = routing.coordinatorAgent();
        if (coordinator == null || coordinator.isBlank()) {
            return;
        }
        ctx.effectiveAgent = coordinator;
        Agent runtime = EffectiveAgentResolver.resolveRuntime(coordinator);
        ctx.resolvedAgent = EffectiveAgentResolver.resolveEffectiveAgent(
                ctx.sessionId, coordinator, runtime != null ? runtime.info() : null);
    }

    /**
     * 用户切回单智能体（非总管/席位）且未携带显式 groupRouting 时，解除遗留群组绑定，
     * 避免 prompt 仍被会商路由到总管。
     */
    private static void releaseGroupBindingIfAgentOutOfScope(
            String sessionId, String agentName, com.winning.ihs.agentrt.chat.group.GroupRouting explicitRouting) {
        if (explicitRouting.isExplicit()) {
            return;
        }
        if (GroupSessionBinder.isCoordinatorAutoBindOptOut(sessionId)) {
            if (GroupSessionBinder.getBoundGroup(sessionId) != null
                    || GroupSessionState.forSession(sessionId).isConsultationActive()) {
                GroupSessionBinder.stopGroupConsultation(sessionId);
                log.info("Stopped group consultation for session {} — coordinator auto-bind opt-out", sessionId);
            }
            return;
        }
        String boundGroup = GroupSessionBinder.getBoundGroup(sessionId);
        if (boundGroup == null) {
            return;
        }
        GroupInfo group = GroupRegistry.get(boundGroup);
        if (group == null) {
            GroupSessionBinder.unbind(sessionId);
            return;
        }
        if (!group.isCoordinatorAgent(agentName) && group.resolveMemberIdByAgent(agentName) == null) {
            GroupSessionBinder.stopGroupConsultation(sessionId);
            log.info("Released group {} from session {} — prompt agent {} is outside group scope",
                    boundGroup, sessionId, agentName);
        }
    }

    /** 会商 DISCUSS 阶段且会话 busy 或有成员 turn 进行中 → 用户插话应入队。 */
    private static boolean shouldQueueUserMessage(String sessionId, GroupSessionState gdc) {
        if (gdc.isAwaitingUser()) {
            return false;
        }
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS) {
            return false;
        }
        return SessionStateTracker.INSTANCE.isBusy(sessionId) || gdc.hasActiveMemberTurn();
    }
}
