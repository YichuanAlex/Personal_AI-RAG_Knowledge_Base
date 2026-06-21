package com.winning.ihs.agentrt.chat.hoster;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.prompt.GroupMemberPromptBuilder;
import com.winning.ihs.agentrt.chat.group.GroupPromptDispatcher;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSpeechContext;
import com.winning.ihs.agentrt.chat.hoster.UserMessageQueue;
import com.winning.ihs.agentrt.chat.hoster.UserMessageQueueFlusher;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 接力叫席 — 拟合成员 prompt 后异步 {@code promptSyntheticUser}，在主会话跑普通 turn。
 */
public final class GroupRelayService {

    private static final Logger log = LoggerFactory.getLogger(GroupRelayService.class);

    public record DispatchResult(boolean dispatched, String memberId, String executor) {
        static DispatchResult skipped() {
            return new DispatchResult(false, null, null);
        }
    }

    private GroupRelayService() {}

    /** 消费队首一席，异步在主会话叫起成员一轮发言。 */
    public static DispatchResult dispatchNextSeatAsync(String sessionId, GroupDiscussionController gdc) {
        if (gdc.getPhase() != GroupDiscussionController.Phase.DISCUSS
                || gdc.isInterrupted()
                || gdc.isAwaitingUser()) {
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
            log.warn("GDC dispatch skip unknown member={} session={}", memberId, sessionId);
            gdc.popRelaySeat();
            return DispatchResult.skipped();
        }
        GroupMemberResolved resolved = GroupMemberResolver.resolve(target);
        if (resolved == null) {
            log.warn("GDC dispatch skip unresolvable member={} session={}", memberId, sessionId);
            gdc.popRelaySeat();
            return DispatchResult.skipped();
        }

        boolean firstSeat = gdc.getLastFinishedMemberId() == null;
        String relayNote = GroupRelayHintBuilder.buildRelayNote(
                group, gdc.getLastFinishedMemberId(), nextSeat, firstSeat);

        gdc.popRelaySeat();
        String prompt = GroupMemberPromptBuilder.build(target, sessionId, groupId, nextSeat, relayNote);

        GroupSpeechContext.register(sessionId, new GroupSpeechContext.Speech(
                groupId, sessionId, memberId, "DISCUSS", gdc.getRound()));
        gdc.markMemberDispatched(memberId, prompt);

        String modelId = ContextHolder.getModelID();
        if (modelId == null || modelId.isBlank()) {
            modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        }
        GroupPromptDispatcher.promptSyntheticUserAsync(
                sessionId, prompt, resolved.executorAgentName(), modelId);

        log.info("GDC dispatchNext session={} member={} executor={} remaining={}",
                sessionId, memberId, resolved.executorAgentName(), gdc.relayQueueSize());
        return new DispatchResult(true, memberId, resolved.executorAgentName());
    }

    /** @return true 若 flush 后已 direct 叫席，调用方应跳过 relay dispatch */
    private static boolean flushUserQueue(String sessionId, GroupDiscussionController gdc) {
        String agent = ContextHolder.getAgentName();
        String modelId = ContextHolder.getModelID();
        if (agent == null || agent.isBlank()) {
            GroupInfo group = gdc.getGroupId() != null ? GroupRegistry.get(gdc.getGroupId()) : null;
            if (group != null) agent = group.getCoordinatorAgent();
        }
        if (modelId == null || modelId.isBlank()) {
            modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        }
        GroupInfo group = gdc.getGroupId() != null ? GroupRegistry.get(gdc.getGroupId()) : null;
        if (group != null) {
            UserMessageQueueFlusher.Result result = UserMessageQueueFlusher.flush(
                    sessionId, agent, modelId, RequestCtx.sessionDirectory(), group, gdc);
            if (result.directDispatched()) {
                log.info("GDC flush skipped relay — direct dispatch from user queue session={}", sessionId);
                return true;
            }
            return false;
        }
        UserMessageQueue.flush(sessionId, agent, modelId, RequestCtx.sessionDirectory());
        return false;
    }
}
