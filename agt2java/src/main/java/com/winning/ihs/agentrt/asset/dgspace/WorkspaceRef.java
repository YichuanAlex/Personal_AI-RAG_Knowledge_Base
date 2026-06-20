package com.winning.ihs.agentrt.asset.dgspace;

import java.nio.file.Path;
import java.util.Objects;

/**
 * 运行时数字空间引用 — 绑定到 {@link com.winning.ihs.agentrt.base.server.RequestCtx}，
 * 供 fs 护栏、MCP 注册与 system prompt 使用。
 */
public class WorkspaceRef {

    private final SpaceType type;
    private final String runtimeId;
    private final Path materialsRoot;
    private final String agentDirId;
    private final String avatarDir;
    private final String ownerUserId;

    public WorkspaceRef(SpaceType type,
                        String runtimeId,
                        Path materialsRoot,
                        String agentDirId,
                        String avatarDir,
                        String ownerUserId) {
        this.type = type;
        this.runtimeId = runtimeId;
        this.materialsRoot = materialsRoot;
        this.agentDirId = agentDirId;
        this.avatarDir = avatarDir;
        this.ownerUserId = ownerUserId;
    }

    public SpaceType type() { return type; }

    public String runtimeId() { return runtimeId; }

    public Path materialsRoot() { return materialsRoot; }

    public String agentDirId() { return agentDirId; }

    public String avatarDir() { return avatarDir; }

    public String ownerUserId() { return ownerUserId; }

    public enum SpaceType {
        AGENT,
        AVATAR,
        GROUP
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WorkspaceRef that)) return false;
        return type == that.type
                && Objects.equals(runtimeId, that.runtimeId)
                && Objects.equals(materialsRoot, that.materialsRoot)
                && Objects.equals(agentDirId, that.agentDirId)
                && Objects.equals(avatarDir, that.avatarDir)
                && Objects.equals(ownerUserId, that.ownerUserId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, runtimeId, materialsRoot, agentDirId, avatarDir, ownerUserId);
    }
}
