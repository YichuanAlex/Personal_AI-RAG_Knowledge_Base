package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.chat.group.GroupOrch;
import com.winning.ihs.agentrt.chat.group.GroupSpeechContext;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组会商与 TodoOrch 互斥桥 — 席内 {@code todo_add} 产生 AGENT_TODO 时 defer relay，
 * 待办编排结束后再恢复主持接力。
 */
public final class GroupTodoGate {

    private static final Logger log = LoggerFactory.getLogger(GroupTodoGate.class);

    private GroupTodoGate() {}

    /** 是否存在未消费的 AGENT_TODO 自动执行意图（prompt.complete 后即将/正在启动 TodoOrch）。 */
    public static boolean hasPendingAgentTodoAutoExecute(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        ExecutionIntent.Info intent = ExecutionIntent.getUnconsumedAutoIntent(sessionId);
        return intent != null && intent.getTrigger() == ExecutionIntent.Trigger.AGENT_TODO;
    }

    /**
     * TodoOrch 结束后恢复会商 relay — 补做 defer 期间未执行的 {@code markMemberFinished}
     * 与 {@link com.winning.ihs.agentrt.chat.group.GroupOrch#notifyTurnComplete}。
     */
    public static void resumeAfterTodoOrchestrator(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        if (GroupOrch.isRunning(sessionId)) {
            GroupOrch.forSession(sessionId).onSessionIdleForTurnExtension();
            log.info("GroupTodoGate resumed direct orch session={}", sessionId);
            return;
        }
        GroupSessionState.restoreIfPresent(sessionId);
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS) {
            return;
        }
        if (gdc.isAwaitingUser() || gdc.isInterrupted()) {
            return;
        }

        GroupInfo group = gdc.getGroupId() != null ? GroupRegistry.get(gdc.getGroupId()) : null;

        String activeMember = gdc.getActiveMemberId();
        if (activeMember != null && !activeMember.isBlank()) {
            gdc.markMemberFinished(activeMember);
            GroupSpeechContext.unregister(sessionId);
            if (group != null) {
                String agent = resolveMemberAgent(group, activeMember);
                if (agent != null) {
                    GroupOrch.notifyTurnComplete(sessionId, agent);
                }
            }
            log.info("GroupTodoGate resumed member relay session={} member={}", sessionId, activeMember);
            return;
        }

        if (group == null) {
            return;
        }

        String coordinator = group.getCoordinatorAgent();
        if (coordinator != null && !coordinator.isBlank()) {
            GroupOrch.notifyTurnComplete(sessionId, coordinator);
            log.info("GroupTodoGate resumed coordinator relay session={}", sessionId);
        }
    }

    private static String resolveMemberAgent(GroupInfo group, String memberId) {
        GroupMember member = group.findMember(memberId);
        if (member == null) {
            return "seat-" + memberId;
        }
        GroupMemberResolved resolved = GroupMemberResolver.resolve(member);
        if (resolved != null && resolved.executorAgentName() != null && !resolved.executorAgentName().isBlank()) {
            return resolved.executorAgentName();
        }
        return "seat-" + memberId;
    }
}
