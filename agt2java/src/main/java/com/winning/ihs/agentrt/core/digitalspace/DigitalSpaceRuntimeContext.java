package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/** 运行时解析 agent/avatar → 数字空间 materialsRoot。 */
public final class DigitalSpaceRuntimeContext {

    private DigitalSpaceRuntimeContext() {}

    public static Optional<DigitalSpaceSpaceRef> resolve(AgentInfo agent, String userId) {
        if (agent == null || !AgentRTProp.INSTANCE.getDigitalSpace().isConfigured()) {
            return Optional.empty();
        }
        if (AvatarHelper.isAvatar(agent)) {
            return resolveAvatar(agent, userId);
        }
        return resolveAgent(agent);
    }

    private static Optional<DigitalSpaceSpaceRef> resolveAgent(AgentInfo agent) {
        Map<String, Object> opts = agent.getOptions();
        String agentDirId = null;
        Path materialsRoot = null;

        if (opts != null) {
            Object rootVal = opts.get("workspace_root");
            if (rootVal instanceof String s && !s.isBlank()) {
                materialsRoot = Path.of(s.trim()).toAbsolutePath().normalize();
            }
            Object dirId = opts.get(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                agentDirId = s.trim();
            }
        }

        if (materialsRoot == null) {
            if (agentDirId == null) {
                agentDirId = agent.getName();
            }
            materialsRoot = DigitalSpacePathResolver.agentDir(
                    DigitalSpacePathResolver.agentsRepo(AgentRTProp.INSTANCE), agentDirId);
        } else if (agentDirId == null) {
            agentDirId = materialsRoot.getFileName().toString();
        }

        return Optional.of(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AGENT,
                agent.getName(),
                materialsRoot,
                agentDirId,
                null,
                null));
    }

    @SuppressWarnings("unchecked")
    private static Optional<DigitalSpaceSpaceRef> resolveAvatar(AgentInfo agent, String userId) {
        Map<String, Object> meta = AvatarHelper.avatarMeta(agent);
        if (meta == null) {
            return Optional.empty();
        }
        Object metaUserId = meta.get("userId");
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        if (metaUserId instanceof String owner && !owner.isBlank() && !owner.equals(userId)) {
            return Optional.empty();
        }

        String instanceId = stringVal(meta.get("instanceId"));
        if (instanceId == null) {
            instanceId = agent.getName();
        }
        String avatarDir = stringVal(meta.get("avatarDir"));

        Path materialsRoot = null;
        Object rootVal = meta.get("workspace_root");
        if (rootVal instanceof String s && !s.isBlank()) {
            materialsRoot = Path.of(s.trim()).toAbsolutePath().normalize();
            if (avatarDir == null) {
                avatarDir = materialsRoot.getFileName().toString();
            }
        }

        if (materialsRoot == null) {
            if (avatarDir == null || avatarDir.isBlank()) {
                return Optional.empty();
            }
            materialsRoot = DigitalSpacePathResolver.avatarDir(
                    DigitalSpacePathResolver.userRepo(AgentRTProp.INSTANCE, userId), avatarDir);
        }

        return Optional.of(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
                instanceId,
                materialsRoot.toAbsolutePath().normalize(),
                null,
                avatarDir,
                userId));
    }

    private static String stringVal(Object value) {
        if (value instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return null;
    }
}
