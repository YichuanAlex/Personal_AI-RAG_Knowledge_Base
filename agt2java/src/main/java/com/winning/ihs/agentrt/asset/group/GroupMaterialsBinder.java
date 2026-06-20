package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 群组会话 materialsRoot — 总管在已绑定群组会话中 cwd 切到 {@code groups/{id}/}。
 */
public final class GroupMaterialsBinder {

    private GroupMaterialsBinder() {}

    public static Optional<WorkspaceRef> coordinatorSpaceRef(String sessionId, AgentInfo agent) {
        if (sessionId == null || sessionId.isBlank() || agent == null) {
            return Optional.empty();
        }
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        if (groupId == null) {
            groupId = sessionId.equals(RequestCtx.currentSessionId())
                    ? GroupSessionBinder.getBoundGroup(RequestCtx.currentSessionId())
                    : null;
        }
        if (groupId == null) {
            return Optional.empty();
        }
        GroupInfo group = GroupRegistry.get(groupId);
        if (group == null || !group.isCoordinatorAgent(agent.getName())) {
            return Optional.empty();
        }
        Path groupRoot = group.resolveGroupRoot();
        if (groupRoot == null || !Files.isDirectory(groupRoot)) {
            return Optional.empty();
        }
        Path normalized = groupRoot.toAbsolutePath().normalize();
        return Optional.of(new WorkspaceRef(
                WorkspaceRef.SpaceType.GROUP,
                groupId,
                normalized,
                null,
                null,
                null));
    }
}
