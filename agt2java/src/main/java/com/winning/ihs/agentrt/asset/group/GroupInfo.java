package com.winning.ihs.agentrt.asset.group;

import java.util.List;
import java.nio.file.Path;

/**
 * 群组定义 — 对应 {@code dgspace/groups/{id}/.agent/group.md} 或旧式 {@code group.yaml}。
 *
 * <p>承载成员名册、分派策略、讨论协议与决策规则；由 {@link GroupRegistry} 解析填充。
 */
public class GroupInfo {

    private String id;
    private String displayName;
    private String description;
    /** 总管 agent 名（须已在 agents 仓注册；群组专用主持用 mode=coordinator，可独立干活的秘书类主持可保留 primary）。 */
    private String coordinatorAgent;
    /** 总管席位配置（v2.1 seats/coordinator/seat.yaml）。 */
    private GroupMember coordinatorSeat;

    private GoalPolicy goal = new GoalPolicy();
    private List<GroupMember> members = List.of();
    private DispatchPolicy dispatch = new DispatchPolicy();
    private DiscussionPolicy discussion = new DiscussionPolicy();
    private DecisionPolicy decision;

    /** 群组受保护 bundle 根（.agent/，运行时绑定，非来自 yaml 正文）。 */
    private String bundleRoot;
    /** group.md Markdown 正文（可选）。 */
    private String protocolMarkdown;
    /** 群组工作空间根 {@code groups/{id}/}（运行时绑定，与 materialsRoot 一致；非来自 yaml 正文）。 */
    private String workspaceRoot;
    /** roster.md 原文（可选，供总管 prompt 注入）。 */
    private String rosterMarkdown;

    // ── 目标闭环 ──
    public static class GoalPolicy {
        private String mode = "until_complete"; // until_complete | single_round | user_confirm_each
        private int maxRounds = 5;
        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public int getMaxRounds() { return maxRounds; }
        public void setMaxRounds(int maxRounds) { this.maxRounds = maxRounds; }
    }

    // ── 分派策略 ──
    public static class Route {
        private String when;   // 正则字符串
        private String assign; // 成员 id 或 "avatar:user/avatar"
        public String getWhen() { return when; }
        public void setWhen(String when) { this.when = when; }
        public String getAssign() { return assign; }
        public void setAssign(String assign) { this.assign = assign; }
    }

    public static class DispatchPolicy {
        private String strategy = "capability_match"; // capability_match | explicit_map | round_robin
        private boolean autoAssign = true;
        private int maxParallel = 3;
        private long defaultTimeoutMs = 300_000L;
        private List<Route> routes = List.of();
        public String getStrategy() { return strategy; }
        public void setStrategy(String strategy) { this.strategy = strategy; }
        public boolean isAutoAssign() { return autoAssign; }
        public void setAutoAssign(boolean autoAssign) { this.autoAssign = autoAssign; }
        public int getMaxParallel() { return maxParallel; }
        public void setMaxParallel(int maxParallel) { this.maxParallel = maxParallel; }
        public long getDefaultTimeoutMs() { return defaultTimeoutMs; }
        public void setDefaultTimeoutMs(long defaultTimeoutMs) { this.defaultTimeoutMs = defaultTimeoutMs; }
        public List<Route> getRoutes() { return routes; }
        public void setRoutes(List<Route> routes) { this.routes = routes != null ? routes : List.of(); }
    }

    // ── 讨论协议 ──
    public static class TurnTaking {
        private String mode = "coordinator";     // coordinator | round_robin | free_parallel
        private String intraRound = "adaptive";  // serial | parallel | adaptive
        private boolean allowMentionJump = true;
        private boolean allowUserInterrupt = true;
        private String defaultOrder = "relevance"; // relevance | roster
        private int maxSpeakersPerRound = 3;
        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getIntraRound() { return intraRound; }
        public void setIntraRound(String intraRound) { this.intraRound = intraRound; }
        public boolean isAllowMentionJump() { return allowMentionJump; }
        public void setAllowMentionJump(boolean allowMentionJump) { this.allowMentionJump = allowMentionJump; }
        public boolean isAllowUserInterrupt() { return allowUserInterrupt; }
        public void setAllowUserInterrupt(boolean allowUserInterrupt) { this.allowUserInterrupt = allowUserInterrupt; }
        public String getDefaultOrder() { return defaultOrder; }
        public void setDefaultOrder(String defaultOrder) { this.defaultOrder = defaultOrder; }
        public int getMaxSpeakersPerRound() { return maxSpeakersPerRound; }
        public void setMaxSpeakersPerRound(int maxSpeakersPerRound) { this.maxSpeakersPerRound = maxSpeakersPerRound; }
    }

    public static class Convergence {
        private String mode = "hybrid";
        private int maxRounds = 4;
        private long maxDurationMs = 600_000L;
        private int quietRounds = 2;
        private boolean requireNoObjection = true;
        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public int getMaxRounds() { return maxRounds; }
        public void setMaxRounds(int maxRounds) { this.maxRounds = maxRounds; }
        public long getMaxDurationMs() { return maxDurationMs; }
        public void setMaxDurationMs(long maxDurationMs) { this.maxDurationMs = maxDurationMs; }
        public int getQuietRounds() { return quietRounds; }
        public void setQuietRounds(int quietRounds) { this.quietRounds = quietRounds; }
        public boolean isRequireNoObjection() { return requireNoObjection; }
        public void setRequireNoObjection(boolean requireNoObjection) { this.requireNoObjection = requireNoObjection; }
    }

    public static class DiscussionPolicy {
        private boolean enabled = true;
        private TurnTaking turnTaking = new TurnTaking();
        private Convergence convergence = new Convergence();
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public TurnTaking getTurnTaking() { return turnTaking; }
        public void setTurnTaking(TurnTaking turnTaking) { this.turnTaking = turnTaking != null ? turnTaking : new TurnTaking(); }
        public Convergence getConvergence() { return convergence; }
        public void setConvergence(Convergence convergence) { this.convergence = convergence != null ? convergence : new Convergence(); }
    }

    // ── 决策（可选） ──
    public static class DecisionPolicy {
        private List<String> priority = List.of();
        private List<String> vetoSeats = List.of();
        private String disclaimer;
        public List<String> getPriority() { return priority; }
        public void setPriority(List<String> priority) { this.priority = priority != null ? priority : List.of(); }
        public List<String> getVetoSeats() { return vetoSeats; }
        public void setVetoSeats(List<String> vetoSeats) { this.vetoSeats = vetoSeats != null ? vetoSeats : List.of(); }
        public String getDisclaimer() { return disclaimer; }
        public void setDisclaimer(String disclaimer) { this.disclaimer = disclaimer; }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCoordinatorAgent() { return coordinatorAgent; }
    public void setCoordinatorAgent(String coordinatorAgent) { this.coordinatorAgent = coordinatorAgent; }
    public GroupMember getCoordinatorSeat() { return coordinatorSeat; }
    public void setCoordinatorSeat(GroupMember coordinatorSeat) { this.coordinatorSeat = coordinatorSeat; }
    public GoalPolicy getGoal() { return goal; }
    public void setGoal(GoalPolicy goal) { this.goal = goal != null ? goal : new GoalPolicy(); }
    public List<GroupMember> getMembers() { return members; }
    public void setMembers(List<GroupMember> members) { this.members = members != null ? members : List.of(); }
    public DispatchPolicy getDispatch() { return dispatch; }
    public void setDispatch(DispatchPolicy dispatch) { this.dispatch = dispatch != null ? dispatch : new DispatchPolicy(); }
    public DiscussionPolicy getDiscussion() { return discussion; }
    public void setDiscussion(DiscussionPolicy discussion) { this.discussion = discussion != null ? discussion : new DiscussionPolicy(); }
    public DecisionPolicy getDecision() { return decision; }
    public void setDecision(DecisionPolicy decision) { this.decision = decision; }
    public String getBundleRoot() { return bundleRoot; }
    public void setBundleRoot(String bundleRoot) { this.bundleRoot = bundleRoot; }
    public String getProtocolMarkdown() { return protocolMarkdown; }
    public void setProtocolMarkdown(String protocolMarkdown) { this.protocolMarkdown = protocolMarkdown; }
    public String getWorkspaceRoot() { return workspaceRoot; }
    public void setWorkspaceRoot(String workspaceRoot) { this.workspaceRoot = workspaceRoot; }

    /** 群组根目录 {@code groups/{id}/}（即工作空间根，与 {@link #getWorkspaceRoot()} 同路径）。 */
    public Path resolveGroupRoot() {
        if (workspaceRoot != null && !workspaceRoot.isBlank()) {
            return Path.of(workspaceRoot).toAbsolutePath().normalize();
        }
        if (bundleRoot != null && !bundleRoot.isBlank()) {
            return Path.of(bundleRoot).toAbsolutePath().normalize().getParent();
        }
        return null;
    }
    public String getRosterMarkdown() { return rosterMarkdown; }
    public void setRosterMarkdown(String rosterMarkdown) { this.rosterMarkdown = rosterMarkdown; }

    /** 按席位 id 查找成员。 */
    public GroupMember findMember(String memberId) {
        if (memberId == null) return null;
        for (GroupMember m : members) {
            if (memberId.equals(m.getId())) return m;
        }
        return null;
    }

    public boolean isCoordinatorAgent(String agentName) {
        return agentName != null && !agentName.isBlank() && agentName.equals(coordinatorAgent);
    }

    /** 将 assistant agent 名解析为席位 id（总管返回 null）。支持 {@code seat-{id}} 与 executor 名。 */
    public String resolveMemberIdByAgent(String agentName) {
        if (agentName == null || agentName.isBlank()) return null;
        for (GroupMember m : members) {
            if (matchesMemberAgent(m, agentName)) {
                return m.getId();
            }
        }
        return null;
    }

    static boolean matchesMemberAgent(GroupMember member, String agentName) {
        if (member == null || agentName == null || agentName.isBlank()) return false;
        GroupSeatRef ref = member.getRef();
        if (agentName.equals(member.getId())) return true;
        if (member.getId() != null && agentName.equals("seat-" + member.getId())) return true;
        if (ref != null && agentName.equals(ref.resolveExecutorName())) return true;
        if (ref != null && ref.getAvatarId() != null && agentName.equals("seat-" + ref.getAvatarId())) return true;
        return false;
    }

    public boolean isParticipantAgent(String agentName) {
        return isCoordinatorAgent(agentName) || resolveMemberIdByAgent(agentName) != null;
    }
}
