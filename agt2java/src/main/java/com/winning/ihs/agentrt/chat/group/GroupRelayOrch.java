package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.prompt.GroupMemberPromptBuilder;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.group.GroupTodoGate;
import com.winning.ihs.agentrt.chat.group.RelayContextBuilder;
import com.winning.ihs.agentrt.chat.group.RelaySeat;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.msg.user.UserMessageQueue;
import com.winning.ihs.agentrt.msg.user.UserMessageQueueFlusher;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组会商（DISCUSS）编排 — seat_queue 叫席、总管 wake、与 direct 模式并列，统一经 {@link GroupOrch} 入口。
 */
public final class GroupRelayOrch {

    private static final Logger log = LoggerFactory.getLogger(GroupRelayOrch.class);

    public record DispatchResult(boolean dispatched, String memberId, String executor) {
        static DispatchResult skipped() {
            return new DispatchResult(false, null, null);
        }
    }

    private GroupRelayOrch() {}

    /** 群组主会话任意席位一轮 {@code end_turn} 后推进叫席队列（非 direct GroupOrch）。 */
    public static void advanceAfterTurn(String sessionId, String finishedAgent) {
        GroupSessionState.restoreIfPresent(sessionId);
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        if (!shouldOrchestrate(sessionId, gdc)) {
            return;
        }

        GroupInfo group = GroupRegistry.get(gdc.getGroupId());
        if (group == null) {
            return;
        }

        boolean coordinator = group.isCoordinatorAgent(finishedAgent);
        if (!coordinator) {
            GroupConvergence.Decision convergence = evaluateConvergence(sessionId, gdc, group);
            gdc.updateConvergence(convergence);
            if (convergence.shouldConverge() && isHardLimitReason(convergence.reason())) {
                log.info("GroupRelayOrch hard limit session={} reason={}", sessionId, convergence.reason());
                gdc.setAwaitingUser(true);
                return;
            }
        }

        if (coordinator) {
            if (gdc.relayQueueSize() > 0) {
                markGroupSessionBusy(sessionId);
                dispatchNextSeatAsync(sessionId, gdc);
            }
            return;
        }

        if (gdc.relayQueueSize() > 0) {
            markGroupSessionBusy(sessionId);
            dispatchNextSeatAsync(sessionId, gdc);
        } else {
            wakeCoordinatorAsync(sessionId, gdc, group);
        }
    }

    /** 消费队首一席，异步在主会话叫起成员一轮发言。 */
    public static DispatchResult dispatchNextSeatAsync(String sessionId, GroupSessionState gdc) {
        if (TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING) {
            log.info("GroupRelayOrch dispatch deferred — TodoOrch running session={}", sessionId);
            return DispatchResult.skipped();
        }
        if (GroupTodoGate.hasPendingAgentTodoAutoExecute(sessionId)) {
            log.info("GroupRelayOrch dispatch deferred — pending AGENT_TODO session={}", sessionId);
            return DispatchResult.skipped();
        }
        if (GroupOrch.isRunning(sessionId)) {
            log.info("GroupRelayOrch dispatch deferred — direct orch running session={}", sessionId);
            return DispatchResult.skipped();
        }
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS
                || gdc.isInterrupted()
                || gdc.isAwaitingUser()) {
            return DispatchResult.skipped();
        }
        if (gdc.hasActiveMemberTurn()) {
            log.info("GroupRelayOrch dispatch skip — member turn active session={} member={}",
                    sessionId, gdc.getActiveMemberId());
            return DispatchResult.skipped();
        }

        RelaySeat nextSeat = gdc.peekRelaySeat();
        if (nextSeat == null || nextSeat.memberId() == null || nextSeat.memberId().isBlank()) {
            return DispatchResult.skipped();
        }

        if (flushUserQueue(sessionId, gdc)) {
            return DispatchResult.skipped();
        }

        String groupId = gdc.getGroupId();
        if (groupId == null) {
            groupId = GroupSessionBinder.getBoundGroup(sessionId);
        }
        GroupInfo group = groupId != null ? GroupRegistry.get(groupId) : null;
        if (group == null) {
            return DispatchResult.skipped();
        }

        String memberId = nextSeat.memberId();
        GroupMember target = group.findMember(memberId);
        if (target == null) {
            log.warn("GroupRelayOrch skip unknown member={} session={}", memberId, sessionId);
            gdc.popRelaySeat();
            return DispatchResult.skipped();
        }
        GroupMemberResolved resolved = GroupMemberResolver.resolve(target);
        if (resolved == null) {
            log.warn("GroupRelayOrch skip unresolvable member={} session={}", memberId, sessionId);
            gdc.popRelaySeat();
            return DispatchResult.skipped();
        }

        int queueSizeBeforePop = gdc.relayQueueSize();
        RelayContextBuilder.RelayDispatchContext ctx = RelayContextBuilder.buildMemberRelay(
                sessionId, group, target, nextSeat, gdc, queueSizeBeforePop);

        gdc.popRelaySeat();
        String prompt = GroupMemberPromptBuilder.buildRelayTurn(target, sessionId, groupId, nextSeat, ctx);

        GroupSpeechContext.register(sessionId, new GroupSpeechContext.Speech(
                groupId, sessionId, memberId, "DISCUSS", gdc.getRound()));
        gdc.markMemberDispatched(memberId, prompt);

        String modelId = ContextHolder.getModelID();
        if (modelId == null || modelId.isBlank()) {
            modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        }
        SeatDispatcher.promptSyntheticUserAsync(
                sessionId, prompt, resolved.executorAgentName(), modelId);

        log.info("GroupRelayOrch dispatch session={} member={} executor={} remaining={}",
                sessionId, memberId, resolved.executorAgentName(), gdc.relayQueueSize());
        return new DispatchResult(true, memberId, resolved.executorAgentName());
    }

    private static GroupConvergence.Decision evaluateConvergence(
            String sessionId, GroupSessionState gdc, GroupInfo group) {
        GroupInfo.Convergence cfg = group.getDiscussion().getConvergence();
        if (gdc.isInterrupted()) {
            return new GroupConvergence.Decision(true, false, "user_interrupt");
        }
        return GroupConvergence.evaluate(sessionId, gdc.getRound(), cfg);
    }

    private static void markGroupSessionBusy(String sessionId) {
        if (SessionStateTracker.INSTANCE != null) {
            SessionStateTracker.INSTANCE.start(sessionId);
        }
    }

    private static boolean shouldOrchestrate(String sessionId, GroupSessionState gdc) {
        if (GroupOrch.isRunning(sessionId)) {
            return false;
        }
        if (gdc.getGroupId() == null || gdc.getGroupId().isBlank()) {
            return false;
        }
        if (gdc.isAwaitingUser()) {
            return false;
        }
        if (gdc.isInterrupted()) {
            return false;
        }
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS) {
            return false;
        }
        if (TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING) {
            return false;
        }
        if (GroupTodoGate.hasPendingAgentTodoAutoExecute(sessionId)) {
            return false;
        }
        return true;
    }

    private static boolean isHardLimitReason(String reason) {
        return "max_rounds".equals(reason) || "max_duration".equals(reason);
    }

    private static void wakeCoordinatorAsync(String sessionId, GroupSessionState gdc, GroupInfo group) {
        String coordinator = group.getCoordinatorAgent();
        if (coordinator == null || coordinator.isBlank()) {
            return;
        }
        String prompt = GroupMemberPromptBuilder.buildCoordinatorWake(sessionId, gdc);
        log.info("GroupRelayOrch waking coordinator={} session={}", coordinator, sessionId);
        markGroupSessionBusy(sessionId);
        SeatDispatcher.promptSyntheticUserAsync(sessionId, prompt, coordinator, null);
    }

    private static boolean flushUserQueue(String sessionId, GroupSessionState gdc) {
        String agent = ContextHolder.getAgentName();
        String modelId = ContextHolder.getModelID();
        if (agent == null || agent.isBlank()) {
            GroupInfo group = gdc.getGroupId() != null ? GroupRegistry.get(gdc.getGroupId()) : null;
            if (group != null) {
                agent = group.getCoordinatorAgent();
            }
        }
        if (modelId == null || modelId.isBlank()) {
            modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        }
        GroupInfo group = gdc.getGroupId() != null ? GroupRegistry.get(gdc.getGroupId()) : null;
        if (group != null) {
            UserMessageQueueFlusher.Result result = UserMessageQueueFlusher.flush(
                    sessionId, agent, modelId, RequestCtx.sessionDirectory(), group, gdc);
            if (result.directDispatched()) {
                log.info("GroupRelayOrch flush skipped relay — direct dispatch session={}", sessionId);
                return true;
            }
            return false;
        }
        UserMessageQueue.flush(sessionId, agent, modelId, RequestCtx.sessionDirectory());
        return false;
    }
}
