package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarService;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.base.server.RequestCtx;

import java.util.List;

/**
 * 有效 Agent 解析 — 委托 {@link GroupSeatScope} 处理 seat 策略与 group bundle。
 */
public final class EffectiveAgentResolver {

    public static final int PRIORITY_GROUP = GroupSeatScope.PRIORITY_GROUP;

    private EffectiveAgentResolver() {}

    public static AgentInfo resolveEffectiveAgent(String sessionId, String agentName, AgentInfo base) {
        return GroupSeatScope.resolveEffectiveAgent(sessionId, agentName, base);
    }

    public static AgentInfo resolveEffectiveAgent(String sessionId, String agentName) {
        AgentInfo effective = resolveEffectiveAgent(sessionId, agentName, resolveBase(agentName));
        if (effective != null) {
            return effective;
        }
        Agent defaultAgent = AgentService.INSTANCE != null ? AgentService.INSTANCE.getDefaultAgent() : null;
        return defaultAgent != null ? defaultAgent.info() : null;
    }

    /** 按名称解析底层配置：应用 agent 或当前用户分身。 */
    public static AgentInfo resolveBase(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        if (AgentService.INSTANCE != null) {
            Agent runtime = AgentService.INSTANCE.getAgent(agentName);
            if (runtime != null) {
                return runtime.info();
            }
        }
        // instance_id 是分身全局唯一标识，优先按它全局查已加载分身（不依赖 user header）
        if (AvatarService.isEnabled()) {
            AvatarInfo byInstance = Avatar.getByInstanceIdIfLoaded(agentName);
            if (byInstance != null) {
                return byInstance;
            }
        }
        // 未命中且带 user header：走按用户加载路径，触发未加载分身的按需加载
        String userId = RequestCtx.currentUserId();
        if (userId == null || userId.isBlank() || !AvatarService.isEnabled()) {
            return null;
        }
        AvatarService.ensureUserLoaded(userId);
        return Avatar.get(userId, agentName);
    }

    /** 按名称解析运行时 Agent（应用 agent 或当前用户分身）。 */
    public static Agent resolveRuntime(String agentName) {
        AgentInfo info = resolveBase(agentName);
        return info != null ? Agent.of(info) : null;
    }

    public static GroupMember findSeatForAgent(String sessionId, String agentName) {
        return GroupSeatScope.findSeat(sessionId, agentName);
    }

    public static GroupInfo findBoundGroup(String sessionId) {
        return GroupSeatScope.findBoundGroup(sessionId);
    }

    public static AgentInfo mergeSeat(AgentInfo base, GroupMember seat) {
        return GroupSeatScope.mergeSeatPolicy(base, seat);
    }

    public static List<BundleRef> appendGroupBundleRefs(List<BundleRef> roots, String sessionId, String agentName) {
        return GroupSeatScope.appendGroupBundleRefs(roots, sessionId, agentName);
    }
}
