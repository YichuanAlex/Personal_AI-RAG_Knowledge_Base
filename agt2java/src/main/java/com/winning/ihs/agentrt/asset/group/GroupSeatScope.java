package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.asset.policy.DbPolicy;
import com.winning.ihs.agentrt.asset.policy.JobPolicy;
import com.winning.ihs.agentrt.asset.policy.RestPolicy;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 群组 seat 级资源作用域 — member 自有池 + group/.agent 授权池，policy 由 seat.yaml 裁剪。
 */
public final class GroupSeatScope {

    public static final int PRIORITY_GROUP = 2;

    private GroupSeatScope() {}

    /** 当前会话/agent 的 seat；非群组成员返回 null。 */
    public static GroupMember findSeat(String sessionId, String agentName) {
        if (sessionId == null || agentName == null || agentName.isBlank()) {
            return null;
        }
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        if (groupId == null) {
            groupId = findGroupIdFromContext();
        }
        if (groupId == null) {
            return null;
        }
        GroupInfo group = GroupRegistry.get(groupId);
        if (group == null) {
            return null;
        }
        if (group.isCoordinatorAgent(agentName)) {
            return group.getCoordinatorSeat();
        }
        String memberId = group.resolveMemberIdByAgent(agentName);
        return memberId != null ? group.findMember(memberId) : null;
    }

    public static GroupInfo findBoundGroup(String sessionId) {
        String groupId = sessionId != null ? GroupSessionBinder.getBoundGroup(sessionId) : null;
        if (groupId == null) {
            groupId = findGroupIdFromContext();
        }
        return groupId != null ? GroupRegistry.get(groupId) : null;
    }

    /** 在基础 BundleRoot 上，为当前 seat 追加 group/.agent（非全员共享，仅 seat 上下文）。 */
    public static List<BundleRef> appendGroupBundleRefs(List<BundleRef> roots, String sessionId, String agentName) {
        GroupInfo group = findBoundGroup(sessionId);
        if (group == null || group.getBundleRoot() == null) {
            return roots;
        }
        GroupMember seat = findSeat(sessionId, agentName);
        if (seat == null && (agentName == null || !group.isCoordinatorAgent(agentName))) {
            return roots;
        }
        Path bundleRoot = Path.of(group.getBundleRoot());
        if (!Files.isDirectory(bundleRoot)) {
            return roots;
        }
        String bundleId = "group-" + group.getId();
        if (roots != null && roots.stream().anyMatch(r -> bundleId.equals(r.bundleId()))) {
            return roots;
        }
        List<BundleRef> merged = new ArrayList<>(roots != null ? roots : List.of());
        merged.add(new BundleRef(bundleRoot, PRIORITY_GROUP, bundleId));
        return List.copyOf(merged);
    }

    /** 解析 seat 会话的 bundle 合并 roots（executor 池 + group/.agent）。 */
    public static List<BundleRef> resolveBundleRoots(GroupMember member,
                                                     String sessionId,
                                                     String agentName) {
        GroupMemberResolved resolved = member != null ? GroupMemberResolver.resolve(member) : null;
        AgentInfo executor = resolved != null ? resolved.agent() : null;
        String scopeAgentName = resolveScopeAgentName(agentName, resolved, member);
        List<BundleRef> roots;
        if (executor != null) {
            roots = BundleRootResolver.resolveBundleRefsForAgentInfo(executor, RequestCtx.currentUserId());
        } else {
            roots = BundleRootResolver.resolveBundleRefsForRequest();
        }
        return appendGroupBundleRefs(roots, sessionId, scopeAgentName);
    }

    private static String resolveScopeAgentName(String agentName,
                                                GroupMemberResolved resolved,
                                                GroupMember member) {
        if (agentName != null && !agentName.isBlank()) {
            return agentName.trim();
        }
        if (resolved != null && resolved.executorAgentName() != null && !resolved.executorAgentName().isBlank()) {
            return resolved.executorAgentName().trim();
        }
        return member != null ? member.getId() : null;
    }

    /** 合并 seat.yaml policy 到 base agent（model/SOUL 仍来自 manifest）。 */
    public static AgentInfo mergeSeatPolicy(AgentInfo base, GroupMember seat) {
        if (base == null || seat == null) {
            return base;
        }
        AgentInfo copy = shallowCopy(base);
        if (seat.getDisplayName() != null && !seat.getDisplayName().isBlank()) {
            copy.setDisplayName(seat.getDisplayName());
        }
        if (seat.getTools() != null) {
            copy.setTools(copyPolicy(seat.getTools()));
        }
        if (seat.getSkills() != null) {
            copy.setSkills(copySkills(seat.getSkills()));
        }
        if (seat.getMcp() != null) {
            copy.setMcp(copyMcp(seat.getMcp()));
        }
        // 席位 hidden 覆盖实体 hidden：null=继承实体；非 null=覆盖（控制群组圆桌展示）
        if (seat.getHidden() != null) {
            copy.setHidden(seat.getHidden());
        }
        return copy;
    }

    /** seat 上下文下的有效 agent：加载 member 执行体 + 合并 seat policy。 */
    public static AgentInfo resolveEffectiveAgent(String sessionId, String agentName, AgentInfo base) {
        if (agentName == null || agentName.isBlank()) {
            return base;
        }
        GroupMember seat = findSeat(sessionId, agentName);
        if (base == null && seat != null) {
            GroupMemberResolved resolved = GroupMemberResolver.resolve(seat);
            if (resolved != null) {
                base = resolved.agent();
            }
        }
        if (base == null) {
            return null;
        }
        if (seat == null) {
            return base;
        }
        return mergeSeatPolicy(base, seat);
    }

    private static String findGroupIdFromContext() {
        String sessionId = RequestCtx.currentSessionId();
        return sessionId != null ? GroupSessionBinder.getBoundGroup(sessionId) : null;
    }

    private static AgentInfo shallowCopy(AgentInfo src) {
        AgentInfo copy = new AgentInfo();
        copy.setName(src.getName());
        copy.setDisplayName(src.getDisplayName());
        copy.setDescription(src.getDescription());
        copy.setMode(src.getMode());
        copy.setNative(src.getNative());
        copy.setHidden(src.getHidden());
        copy.setModel(src.getModel());
        copy.setVariant(src.getVariant());
        copy.setPrompt(src.getPrompt());
        copy.setOptions(src.getOptions() != null ? new LinkedHashMap<>(src.getOptions()) : Map.of());
        copy.setSteps(src.getSteps());
        copy.setTemperature(src.getTemperature());
        copy.setTopP(src.getTopP());
        copy.setColor(src.getColor());
        copy.setTools(copyPolicy(src.getTools()));
        copy.setSkills(copySkills(src.getSkills()));
        copy.setMcp(copyMcp(src.getMcp()));
        copy.setA2ui(copyA2ui(src.getA2ui()));
        copy.setRest(copyRest(src.getRest()));
        copy.setDbs(copyDbs(src.getDbs()));
        copy.setJobs(copyJobs(src.getJobs()));
        copy.setMaxDepth(src.getMaxDepth());
        copy.setDefault(src.isDefault());
        return copy;
    }

    private static ToolsPolicy copyPolicy(ToolsPolicy src) {
        if (src == null) return null;
        ToolsPolicy p = ToolsPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static SkillsPolicy copySkills(SkillsPolicy src) {
        if (src == null) return null;
        SkillsPolicy p = SkillsPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static McpPolicy copyMcp(McpPolicy src) {
        if (src == null) return null;
        McpPolicy p = McpPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static A2uiPolicy copyA2ui(A2uiPolicy src) {
        if (src == null) return null;
        A2uiPolicy p = A2uiPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static RestPolicy copyRest(RestPolicy src) {
        if (src == null) return null;
        RestPolicy p = RestPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static DbPolicy copyDbs(DbPolicy src) {
        if (src == null) return null;
        DbPolicy p = DbPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }

    private static JobPolicy copyJobs(JobPolicy src) {
        if (src == null) return null;
        JobPolicy p = JobPolicy.builder().build();
        p.setAllow(src.getAllow() != null ? List.copyOf(src.getAllow()) : null);
        p.setDeny(src.getDeny() != null ? List.copyOf(src.getDeny()) : null);
        p.setAsk(src.getAsk() != null ? List.copyOf(src.getAsk()) : null);
        return p;
    }
}
