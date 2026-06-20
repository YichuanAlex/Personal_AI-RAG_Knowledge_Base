package com.winning.ihs.agentrt.asset.group;

/**
 * 席位对底层执行体的引用 — 不复制 {@link com.winning.ihs.agentrt.asset.agent.AgentInfo}
 * 或 {@link com.winning.ihs.agentrt.asset.avatar.AvatarInfo} 的基础字段。
 *
 * <ul>
 *   <li>{@link Kind#AGENT} — 引用 {@code agents/{name}} 应用智能体</li>
 *   <li>{@link Kind#AVATAR} — 引用 {@code doppel/{user}/{avatarId}} 数字分身</li>
 * </ul>
 */
public class GroupSeatRef {

    public enum Kind { AGENT, AVATAR }

    private Kind kind = Kind.AGENT;
    /** kind=AGENT 时：agents 仓 agent 名（如 stkhds）。 */
    private String agent;
    /** kind=AVATAR 时：分身所属用户 code。 */
    private String userCode;
    /** kind=AVATAR 时：分身 instance / 目录名。 */
    private String avatarId;
    /** kind=AVATAR 时：doppel 相对路径提示（如 doppel/admin/emolin）。 */
    private String doppelPath;

    public GroupSeatRef() {}

    public static GroupSeatRef agentRef(String agentName) {
        GroupSeatRef ref = new GroupSeatRef();
        ref.kind = Kind.AGENT;
        ref.agent = agentName;
        return ref;
    }

    public static GroupSeatRef avatarRef(String userCode, String avatarId, String doppelPath) {
        GroupSeatRef ref = new GroupSeatRef();
        ref.kind = Kind.AVATAR;
        ref.userCode = userCode;
        ref.avatarId = avatarId;
        ref.doppelPath = doppelPath;
        return ref;
    }

    public Kind getKind() { return kind; }

    public void setKind(Kind kind) { this.kind = kind != null ? kind : Kind.AGENT; }

    public String getAgent() { return agent; }

    public void setAgent(String agent) { this.agent = agent; }

    public String getUserCode() { return userCode; }

    public void setUserCode(String userCode) { this.userCode = userCode; }

    public String getAvatarId() { return avatarId; }

    public void setAvatarId(String avatarId) { this.avatarId = avatarId; }

    public String getDoppelPath() { return doppelPath; }

    public void setDoppelPath(String doppelPath) { this.doppelPath = doppelPath; }

    public boolean isAgent() { return kind == Kind.AGENT; }

    public boolean isAvatar() { return kind == Kind.AVATAR; }

    /**
     * 解析底层执行体标识：AGENT 返回 agent 名；AVATAR 返回 avatarId。
     * 完整 {@link AgentInfo} 由 {@link GroupMemberResolver} 加载。
     */
    public String resolveExecutorName() {
        if (isAgent()) {
            return agent != null && !agent.isBlank() ? agent.trim() : null;
        }
        return avatarId != null && !avatarId.isBlank() ? avatarId.trim() : null;
    }
}
