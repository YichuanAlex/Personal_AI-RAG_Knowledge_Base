package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组成员解析 — 从席位 {@link GroupSeatRef} 加载底层 {@link AgentInfo} / {@link AvatarInfo}。
 */
public final class GroupMemberResolver {

    private static final Logger log = LoggerFactory.getLogger(GroupMemberResolver.class);

    private GroupMemberResolver() {}

    public static GroupMemberResolved resolve(GroupMember member) {
        if (member == null || member.getRef() == null) return null;
        GroupSeatRef ref = member.getRef();
        if (ref.isAvatar()) {
            return resolveAvatar(ref);
        }
        return resolveAgent(ref, member.getId());
    }

    private static GroupMemberResolved resolveAgent(GroupSeatRef ref, String memberId) {
        String agentName = ref.resolveExecutorName();
        if (agentName == null || agentName.isBlank()) {
            agentName = memberId;
        }
        if (agentName == null || agentName.isBlank()) {
            log.warn("Group seat agent ref has no agent name");
            return null;
        }
        Agent runtime = AgentService.INSTANCE.getAgent(agentName);
        AgentInfo agent = runtime != null ? runtime.info() : null;
        if (agent == null) {
            log.warn("Group seat agent not found: {}", agentName);
            return null;
        }
        return new GroupMemberResolved(agent, agentName);
    }

    private static GroupMemberResolved resolveAvatar(GroupSeatRef ref) {
        String userCode = ref.getUserCode();
        String avatarId = ref.getAvatarId();
        if (userCode == null || userCode.isBlank() || avatarId == null || avatarId.isBlank()) {
            log.warn("Group seat avatar ref missing user_code/avatar_id");
            return null;
        }
        AvatarInfo direct = Avatar.get(userCode, avatarId);
        if (direct != null) {
            return new GroupMemberResolved(direct, direct.getName());
        }
        for (AvatarInfo avatar : Avatar.list(userCode)) {
            String dir = avatar.getAvatarDir();
            if (avatarId.equals(dir) || avatarId.equals(avatar.getName())) {
                return new GroupMemberResolved(avatar, avatar.getName());
            }
        }
        log.warn("Group seat avatar not found: user={}, avatar={}", userCode, avatarId);
        return null;
    }
}
