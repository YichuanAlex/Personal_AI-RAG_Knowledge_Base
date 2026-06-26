package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.store.SessionGroupData;
import com.winning.ihs.agentrt.msg.user.UserMessageQueue;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 群组会商会话状态 — 每主会话唯一：phase、seat_queue、awaitingUser、activeMember 等。
 *
 * <p>编排推进由 {@link GroupOrch} / {@link GroupRelayOrch} 负责；本类仅维护进程内状态（不落盘），不是 LLM「主持器」。
 * 会话级群身份见 {@link SessionGroupData}。
 */
public final class GroupSessionState {

    private static final Logger log = LoggerFactory.getLogger(GroupSessionState.class);

    public enum ControlMode { HostDrive, RelayDrive }
    public enum Phase { DISCUSS, EXECUTE, COMPLETED }

    private static final ConcurrentHashMap<String, GroupSessionState> INSTANCES = new ConcurrentHashMap<>();

    private final String sessionId;
    private volatile String groupId;
    private volatile ControlMode controlMode = ControlMode.HostDrive;
    private volatile Phase phase = Phase.DISCUSS;
    private volatile int round = 1;
    private volatile boolean interrupted = false;
    private volatile boolean awaitingUser = false;
    private final CopyOnWriteArrayList<RelaySeat> relayQueue = new CopyOnWriteArrayList<>();
    private volatile String activeMemberId;
    private volatile String lastRelayPrompt;
    private volatile String lastFinishedMemberId;
    private volatile Boolean convergenceShouldConverge;
    private volatile Boolean convergenceNeedsArbitration;
    private volatile String convergenceReason;
    private volatile UtteranceKind lastUtteranceKind;
    /** 当前 relay 段总席位数（replace/set 时写入，队列清空时归零）。 */
    private volatile int relaySegmentSize;

    private GroupSessionState(String sessionId) {
        this.sessionId = sessionId;
    }

    public static GroupSessionState forSession(String sessionId) {
        return INSTANCES.computeIfAbsent(sessionId, GroupSessionState::new);
    }

    public static void remove(String sessionId) {
        INSTANCES.remove(sessionId);
    }

    // ── lifecycle ──

    public synchronized void start(String groupId) {
        this.groupId = groupId;
        this.controlMode = ControlMode.HostDrive;
        this.phase = Phase.DISCUSS;
        this.round = 1;
        this.interrupted = false;
        this.awaitingUser = false;
        this.relayQueue.clear();
        this.activeMemberId = null;
        this.lastRelayPrompt = null;
        this.lastFinishedMemberId = null;
        this.convergenceShouldConverge = null;
        this.convergenceNeedsArbitration = null;
        this.convergenceReason = null;
        this.lastUtteranceKind = null;
        this.relaySegmentSize = 0;
        GroupConvergence.startDiscussion(sessionId);
        SessionGroupData.writeGroup(sessionId, groupId, true);
        broadcastStatus("start");
        log.info("GSS[{}] started group={}", sessionId, groupId);
    }

    public synchronized void interrupt() {
        this.interrupted = true;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        broadcastStatus("user_interrupt");
    }

    public synchronized void toExecute() {
        this.phase = Phase.EXECUTE;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        broadcastStatus("execute");
    }

    /** 会商已结束（EXECUTE）后，用户新议题或 seat_queue 新 relay 段时回到 DISCUSS。 */
    public synchronized void resumeDiscussPhase() {
        if (phase != Phase.EXECUTE) {
            return;
        }
        this.phase = Phase.DISCUSS;
        this.round++;
        this.interrupted = false;
        broadcastStatus("resume_discuss");
        log.info("GSS[{}] resumed DISCUSS phase round={}", sessionId, round);
    }

    public synchronized void complete() {
        this.phase = Phase.COMPLETED;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        GroupConvergence.clear(sessionId);
        SessionGroupData.writeGroup(sessionId, groupId, true);
        broadcastStatus("completed");
        INSTANCES.remove(sessionId);
    }

    /** 用户切回单智能体 / POST group/stop：清除会商状态，不再注入主持人 prompt。 */
    public synchronized void stopConsultation() {
        this.groupId = null;
        this.controlMode = ControlMode.HostDrive;
        this.phase = Phase.DISCUSS;
        this.round = 1;
        this.interrupted = false;
        this.awaitingUser = false;
        this.relayQueue.clear();
        this.activeMemberId = null;
        this.lastRelayPrompt = null;
        this.lastFinishedMemberId = null;
        this.convergenceShouldConverge = null;
        this.convergenceNeedsArbitration = null;
        this.convergenceReason = null;
        this.lastUtteranceKind = null;
        this.relaySegmentSize = 0;
        GroupConvergence.clear(sessionId);
        SessionGroupData.writeGroup(sessionId, groupId, false);
        broadcastStatus("stopped");
        INSTANCES.remove(sessionId);
        log.info("GSS[{}] consultation stopped", sessionId);
    }

    /** 显式 startGroup 之后为 true；仅 bind 未 start 或已 stop 时为 false。 */
    public boolean isConsultationActive() {
        return groupId != null && !groupId.isBlank();
    }

    public synchronized void setAwaitingUser(boolean awaitingUser) {
        this.awaitingUser = awaitingUser;
        broadcastStatus(awaitingUser ? "awaiting_user" : "resume_orchestration");
    }

    public boolean isAwaitingUser() {
        return awaitingUser;
    }

    // ── relay queue ──

    public synchronized List<String> listRelayQueue() {
        return relayQueue.stream().map(RelaySeat::memberId).toList();
    }

    public synchronized List<RelaySeat> listRelaySeats() {
        return List.copyOf(relayQueue);
    }

    public synchronized int relayQueueSize() {
        return relayQueue.size();
    }

    public synchronized List<String> replaceRelayQueue(List<String> members) {
        return replaceRelaySeats(toSeats(members, null));
    }

    public synchronized List<String> replaceRelaySeats(List<RelaySeat> seats) {
        relayQueue.clear();
        if (seats != null) {
            for (RelaySeat seat : seats) {
                if (seat != null && seat.memberId() != null && !seat.memberId().isBlank()) {
                    relayQueue.add(seat);
                }
            }
        }
        if (!relayQueue.isEmpty()) {
            controlMode = ControlMode.RelayDrive;
            awaitingUser = false;
            relaySegmentSize = relayQueue.size();
            resumeDiscussPhase();
        } else {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
        }
        broadcastStatus("relay_queue_set");
        return listRelayQueue();
    }

    public synchronized List<String> appendRelayQueue(List<String> members) {
        return appendRelaySeats(toSeats(members, null));
    }

    public synchronized List<String> appendRelaySeats(List<RelaySeat> seats) {
        if (seats != null) {
            for (RelaySeat seat : seats) {
                if (seat == null || seat.memberId() == null || seat.memberId().isBlank()) continue;
                boolean exists = relayQueue.stream()
                        .anyMatch(s -> seat.memberId().equals(s.memberId()));
                if (!exists) {
                    relayQueue.add(seat);
                }
            }
        }
        if (!relayQueue.isEmpty()) {
            controlMode = ControlMode.RelayDrive;
            awaitingUser = false;
            relaySegmentSize = relayQueue.size();
            resumeDiscussPhase();
        }
        broadcastStatus("relay_queue_append");
        return listRelayQueue();
    }

    public synchronized List<String> removeFromRelayQueue(List<String> members) {
        if (members != null) {
            for (String m : members) {
                if (m != null) relayQueue.removeIf(s -> m.trim().equals(s.memberId()));
            }
        }
        if (relayQueue.isEmpty()) {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
        }
        broadcastStatus("relay_queue_remove");
        return listRelayQueue();
    }

    public synchronized List<String> clearRelayQueue() {
        relayQueue.clear();
        controlMode = ControlMode.HostDrive;
        relaySegmentSize = 0;
        broadcastStatus("relay_queue_clear");
        return List.of();
    }

    public synchronized String peekRelayQueue() {
        RelaySeat head = peekRelaySeat();
        return head == null ? null : head.memberId();
    }

    public synchronized RelaySeat peekRelaySeat() {
        return relayQueue.isEmpty() ? null : relayQueue.get(0);
    }

    public synchronized String popRelayQueue() {
        RelaySeat seat = popRelaySeat();
        return seat == null ? null : seat.memberId();
    }

    public synchronized RelaySeat popRelaySeat() {
        if (relayQueue.isEmpty()) {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
            return null;
        }
        RelaySeat head = relayQueue.remove(0);
        if (relayQueue.isEmpty()) {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
        }
        return head;
    }

    /** v0.7：软覆盖队首下一席 hint，不改顺序。 */
    public synchronized boolean setNextHintForHead(String hint) {
        if (relayQueue.isEmpty() || hint == null || hint.isBlank()) {
            return false;
        }
        RelaySeat head = relayQueue.get(0);
        relayQueue.set(0, new RelaySeat(head.memberId(), hint.trim(), head.topic()));
        broadcastStatus("seat_queue_set_next_hint");
        return true;
    }

    // ── member turn tracking ──

    /** 编排器已异步发出成员 prompt，主会话即将/正在跑该席 turn。 */
    public synchronized void markMemberDispatched(String memberId, String prompt) {
        this.activeMemberId = memberId;
        this.lastRelayPrompt = prompt;
        this.controlMode = ControlMode.RelayDrive;
        if (SessionStateTracker.INSTANCE != null) {
            SessionStateTracker.INSTANCE.start(sessionId);
        }
        broadcastStatus("member_turn_started");
    }

    /** 成员在主会话完成一轮 {@code end_turn} 后由 Turn 扩展调用。 */
    public synchronized void markMemberFinished(String memberId) {
        if (activeMemberId != null && !activeMemberId.equals(memberId)) {
            return;
        }
        String finishedMember = activeMemberId != null ? activeMemberId : memberId;
        activeMemberId = null;
        lastFinishedMemberId = finishedMember;

        if (relayQueue.isEmpty()) {
            controlMode = ControlMode.HostDrive;
            broadcastStatus("member_done_host_drive");
            log.info("GSS[{}] member {} done, queue empty -> HostDrive", sessionId, finishedMember);
        } else {
            controlMode = ControlMode.RelayDrive;
            broadcastStatus("member_done_relay_continue");
            log.info("GSS[{}] member {} done, {} remaining in relay", sessionId, finishedMember, relayQueue.size());
        }
    }

    /** busy 时用户点名抢占话筒 — 清除 activeMember 但不 mark finished。 */
    public synchronized void preemptActiveMemberTurn() {
        if (activeMemberId == null) return;
        activeMemberId = null;
        lastRelayPrompt = null;
        broadcastStatus("member_preempted");
        log.info("GSS[{}] active member preempted by user mention jump", sessionId);
    }

    public boolean hasActiveMemberTurn() {
        return activeMemberId != null && !activeMemberId.isBlank();
    }

    public String getActiveMemberId() {
        return activeMemberId;
    }

    public int getRelaySegmentSize() {
        return relaySegmentSize;
    }

    public String getLastRelayPrompt() { return lastRelayPrompt; }

    public String getLastFinishedMemberId() { return lastFinishedMemberId; }

    public synchronized void setLastUtteranceKind(UtteranceKind kind) {
        this.lastUtteranceKind = kind;
    }

    public UtteranceKind getLastUtteranceKind() { return lastUtteranceKind; }

    public synchronized void updateConvergence(GroupConvergence.Decision decision) {
        if (decision == null) return;
        this.convergenceShouldConverge = decision.shouldConverge();
        this.convergenceNeedsArbitration = decision.needsArbitration();
        this.convergenceReason = decision.reason();
        broadcastStatus("convergence");
    }

    // ── getters ──

    public String getSessionId() { return sessionId; }

    public String getGroupId() { return groupId; }
    public ControlMode getControlMode() { return controlMode; }
    public Phase getPhase() { return phase; }
    public int getRound() { return round; }
    public boolean isInterrupted() { return interrupted; }

    public synchronized void nextRound() {
        round++;
        broadcastStatus("next_round");
    }

    public Map<String, Object> toStatusMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sessionId", sessionId);
        m.put("groupId", groupId);
        m.put("phase", phase.name());
        m.put("controlMode", controlMode.name());
        m.put("round", round);
        m.put("interrupted", interrupted);
        m.put("awaitingUser", awaitingUser);
        m.put("relayQueue", listRelayQueue());
        m.put("relayQueueRemaining", relayQueue.size());
        m.put("userQueueDepth", UserMessageQueue.depth(sessionId));
        m.put("activeMember", activeMemberId);
        m.put("hasActiveMemberTurn", hasActiveMemberTurn());
        if (convergenceShouldConverge != null) {
            m.put("shouldConverge", convergenceShouldConverge);
            m.put("needsArbitration", Boolean.TRUE.equals(convergenceNeedsArbitration));
            if (convergenceReason != null) m.put("convergenceReason", convergenceReason);
        }
        if (lastUtteranceKind != null) m.put("lastUtteranceKind", lastUtteranceKind.name());
        return m;
    }

    private void broadcastStatus(String reason) {
        Map<String, Object> event = new java.util.LinkedHashMap<>(toStatusMap());
        event.put("reason", reason);
        GroupSseHelper.broadcast("group.phase", event);
    }

    private static List<RelaySeat> toSeats(List<String> members, List<String> hints) {
        List<RelaySeat> seats = new ArrayList<>();
        if (members == null) return seats;
        for (int i = 0; i < members.size(); i++) {
            String member = members.get(i);
            if (member == null || member.isBlank()) continue;
            String hint = hints != null && i < hints.size() ? hints.get(i) : null;
            seats.add(new RelaySeat(member.trim(), hint, null));
        }
        return seats;
    }

}
