package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.core.project.Storage;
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
 * <p>编排推进由 {@link GroupOrch} / {@link GroupRelayOrch} 负责；本类只做状态持久化，不是 LLM「主持器」。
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
        persist();
        broadcastStatus("start");
        log.info("GSS[{}] started group={}", sessionId, groupId);
    }

    public synchronized void interrupt() {
        this.interrupted = true;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        persist();
        broadcastStatus("user_interrupt");
    }

    public synchronized void toExecute() {
        this.phase = Phase.EXECUTE;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        persist();
        broadcastStatus("execute");
    }

    public synchronized void complete() {
        this.phase = Phase.COMPLETED;
        this.controlMode = ControlMode.HostDrive;
        this.relayQueue.clear();
        GroupConvergence.clear(sessionId);
        persist();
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
        try {
            Storage.remove(storageKey(sessionId));
        } catch (Exception ignored) {
        }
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
        persist();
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
        } else {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
        }
        persist();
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
        }
        persist();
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
        persist();
        broadcastStatus("relay_queue_remove");
        return listRelayQueue();
    }

    public synchronized List<String> clearRelayQueue() {
        relayQueue.clear();
        controlMode = ControlMode.HostDrive;
        relaySegmentSize = 0;
        persist();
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
            persist();
            return null;
        }
        RelaySeat head = relayQueue.remove(0);
        if (relayQueue.isEmpty()) {
            controlMode = ControlMode.HostDrive;
            relaySegmentSize = 0;
        }
        persist();
        return head;
    }

    /** v0.7：软覆盖队首下一席 hint，不改顺序。 */
    public synchronized boolean setNextHintForHead(String hint) {
        if (relayQueue.isEmpty() || hint == null || hint.isBlank()) {
            return false;
        }
        RelaySeat head = relayQueue.get(0);
        relayQueue.set(0, new RelaySeat(head.memberId(), hint.trim(), head.topic()));
        persist();
        broadcastStatus("seat_queue_set_next_hint");
        return true;
    }

    // ── member turn tracking ──

    /** 编排器已异步发出成员 prompt，主会话即将/正在跑该席 turn。 */
    public synchronized void markMemberDispatched(String memberId, String prompt) {
        this.activeMemberId = memberId;
        this.lastRelayPrompt = prompt;
        this.controlMode = ControlMode.RelayDrive;
        persist();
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
            persist();
            broadcastStatus("member_done_host_drive");
            log.info("GSS[{}] member {} done, queue empty -> HostDrive", sessionId, finishedMember);
        } else {
            controlMode = ControlMode.RelayDrive;
            persist();
            broadcastStatus("member_done_relay_continue");
            log.info("GSS[{}] member {} done, {} remaining in relay", sessionId, finishedMember, relayQueue.size());
        }
    }

    /** busy 时用户点名抢占话筒 — 清除 activeMember 但不 mark finished。 */
    public synchronized void preemptActiveMemberTurn() {
        if (activeMemberId == null) return;
        activeMemberId = null;
        lastRelayPrompt = null;
        persist();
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
        persist();
    }

    public UtteranceKind getLastUtteranceKind() { return lastUtteranceKind; }

    public synchronized void updateConvergence(GroupConvergence.Decision decision) {
        if (decision == null) return;
        this.convergenceShouldConverge = decision.shouldConverge();
        this.convergenceNeedsArbitration = decision.needsArbitration();
        this.convergenceReason = decision.reason();
        persist();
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
        persist();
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

    // ── persistence ──

    private void persist() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("groupId", groupId);
        state.put("controlMode", controlMode.name());
        state.put("phase", phase.name());
        state.put("round", round);
        state.put("interrupted", interrupted);
        state.put("awaitingUser", awaitingUser);
        List<Map<String, Object>> seats = new ArrayList<>();
        for (RelaySeat seat : relayQueue) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("memberId", seat.memberId());
            if (seat.hint() != null) row.put("hint", seat.hint());
            if (seat.topic() != null) row.put("topic", seat.topic());
            seats.add(row);
        }
        state.put("relayQueue", seats);
        state.put("activeMemberId", activeMemberId);
        state.put("lastFinishedMemberId", lastFinishedMemberId);
        state.put("convergenceShouldConverge", convergenceShouldConverge);
        state.put("convergenceNeedsArbitration", convergenceNeedsArbitration);
        state.put("convergenceReason", convergenceReason);
        if (lastUtteranceKind != null) state.put("lastUtteranceKind", lastUtteranceKind.name());
        state.put("relaySegmentSize", relaySegmentSize);
        Storage.write(storageKey(sessionId), state);
    }

    @SuppressWarnings("unchecked")
    public static void restoreIfPresent(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            Map<String, Object> state = Storage.read(storageKey(sessionId), Map.class);
            if (state == null) return;
            GroupSessionState gdc = forSession(sessionId);
            synchronized (gdc) {
                gdc.groupId = str(state.get("groupId"));
                gdc.controlMode = parseControlMode(str(state.get("controlMode")));
                gdc.phase = parsePhase(str(state.get("phase")));
                gdc.round = intVal(state.get("round"), 1);
                gdc.interrupted = Boolean.TRUE.equals(state.get("interrupted"));
                gdc.awaitingUser = Boolean.TRUE.equals(state.get("awaitingUser"));
                gdc.relayQueue.clear();
                Object rq = state.get("relayQueue");
                if (rq instanceof List<?> list) {
                    for (Object o : list) {
                        RelaySeat seat = parseRelaySeat(o);
                        if (seat != null) gdc.relayQueue.add(seat);
                    }
                }
                gdc.activeMemberId = str(state.get("activeMemberId"));
                gdc.lastFinishedMemberId = str(state.get("lastFinishedMemberId"));
                if (state.get("convergenceShouldConverge") instanceof Boolean b) {
                    gdc.convergenceShouldConverge = b;
                }
                if (state.get("convergenceNeedsArbitration") instanceof Boolean b) {
                    gdc.convergenceNeedsArbitration = b;
                }
                gdc.convergenceReason = str(state.get("convergenceReason"));
                String kindStr = str(state.get("lastUtteranceKind"));
                if (kindStr != null) {
                    try {
                        gdc.lastUtteranceKind = UtteranceKind.valueOf(kindStr);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                gdc.relaySegmentSize = intVal(state.get("relaySegmentSize"), gdc.relayQueue.size());
            }
        } catch (Exception ignored) {
        }
    }

    private void broadcastStatus(String reason) {
        Map<String, Object> event = new LinkedHashMap<>(toStatusMap());
        event.put("reason", reason);
        GroupSseHelper.broadcast("group.phase", event);
    }

    private static String[] storageKey(String sessionId) {
        return new String[]{"group_discussion", sessionId};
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

    private static RelaySeat parseRelaySeat(Object o) {
        if (o instanceof String s && !s.isBlank()) {
            return new RelaySeat(s.trim());
        }
        if (o instanceof Map<?, ?> map) {
            String memberId = str(map.get("memberId"));
            if (memberId == null) memberId = str(map.get("member"));
            if (memberId == null || memberId.isBlank()) return null;
            return new RelaySeat(memberId, str(map.get("hint")), str(map.get("topic")));
        }
        return null;
    }

    private static ControlMode parseControlMode(String s) {
        if (s == null) return ControlMode.HostDrive;
        try {
            return ControlMode.valueOf(s);
        } catch (IllegalArgumentException e) {
            return ControlMode.HostDrive;
        }
    }

    private static Phase parsePhase(String s) {
        if (s == null) return Phase.DISCUSS;
        try {
            return Phase.valueOf(s);
        } catch (IllegalArgumentException e) {
            return Phase.DISCUSS;
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static int intVal(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o != null ? Integer.parseInt(String.valueOf(o)) : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
