package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import java.util.List;
import java.util.Map;

/**
 * 群内席位 — {@link #ref} 指向 agent/avatar 执行体，{@code overlay} 字段仅描述群内角色与策略覆盖。
 *
 * <p>来自 {@code group.yaml} members[] 或 {@code seats/{id}/seat.yaml}。
 * 基础 model/prompt/SOUL 仍由被引用的 agent/doppel 提供；seat 只管群内 skills/mcp/tools 收窄与路由 hint。
 */
public class GroupMember {

    /** 群内席位 id（seats 目录名 / group.md members[].id）。 */
    private String id;
    /** 底层执行体引用。 */
    private GroupSeatRef ref = new GroupSeatRef();

    // ── 群内 overlay（非 agent/avatar 本体定义）──
    /** 群内展示名 override（缺省用底层 agent/avatar displayName）。 */
    private String displayName;
    /** 角色描述（供总管 / 成员 prompt）。 */
    private String role;
    /** 是否为总管席位。 */
    private boolean coordinator;
    /** 限定该席位调用的技能视角（通常来自 seat skills.allow）。 */
    private List<String> skillFocus = List.of();
    /** 能力标签（capability_match / 文本点名路由）。 */
    private List<String> capabilities = List.of();
    /** 提示总管该成员擅长的工具族。 */
    private List<String> toolsHint = List.of();
    /** 合成 user 兜底 hint（relay_queue 未给 hint 时注入）。 */
    private Map<String, String> onCall = Map.of();

    /**
     * 席位可见性覆盖：{@code null}=继承实体 hidden；
     * 非 null 则覆盖实体 hidden，控制群组圆桌是否展示该席位。
     */
    private Boolean hidden;

    // ── seat 级 policy overlay（合并时覆盖 doppel/agent manifest）──
    private ToolsPolicy tools;
    private SkillsPolicy skills;
    private McpPolicy mcp;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public GroupSeatRef getRef() { return ref; }
    public void setRef(GroupSeatRef ref) { this.ref = ref != null ? ref : new GroupSeatRef(); }

    public GroupSeatRef.Kind getKind() { return ref.getKind(); }
    public void setKind(GroupSeatRef.Kind kind) { ref.setKind(kind); }

    public String getAgent() { return ref.getAgent(); }
    public void setAgent(String agent) { ref.setAgent(agent); }

    public String getAvatarUserCode() { return ref.getUserCode(); }
    public void setAvatarUserCode(String avatarUserCode) { ref.setUserCode(avatarUserCode); }

    public String getAvatarId() { return ref.getAvatarId(); }
    public void setAvatarId(String avatarId) { ref.setAvatarId(avatarId); }

    public String getDoppelPath() { return ref.getDoppelPath(); }
    public void setDoppelPath(String doppelPath) { ref.setDoppelPath(doppelPath); }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public boolean isCoordinator() { return coordinator; }
    public void setCoordinator(boolean coordinator) { this.coordinator = coordinator; }

    public List<String> getSkillFocus() { return skillFocus; }
    public void setSkillFocus(List<String> skillFocus) { this.skillFocus = skillFocus != null ? skillFocus : List.of(); }

    public List<String> getCapabilities() { return capabilities; }
    public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities != null ? capabilities : List.of(); }

    public List<String> getToolsHint() { return toolsHint; }
    public void setToolsHint(List<String> toolsHint) { this.toolsHint = toolsHint != null ? toolsHint : List.of(); }

    public ToolsPolicy getTools() { return tools; }
    public void setTools(ToolsPolicy tools) { this.tools = tools; }

    public SkillsPolicy getSkills() { return skills; }
    public void setSkills(SkillsPolicy skills) { this.skills = skills; }

    public McpPolicy getMcp() { return mcp; }
    public void setMcp(McpPolicy mcp) { this.mcp = mcp; }

    public Map<String, String> getOnCall() { return onCall; }
    public void setOnCall(Map<String, String> onCall) { this.onCall = onCall != null ? onCall : Map.of(); }

    public Boolean getHidden() { return hidden; }
    public void setHidden(Boolean hidden) { this.hidden = hidden; }

    /** 合成 user 兜底 hint（on_call.default）。 */
    public String getOnCallDefault() {
        return onCall.get("default");
    }

    /** 底层执行体标识；完整 AgentInfo 由 {@link GroupMemberResolver} 解析。 */
    public String resolveExecutorAgent() {
        String executor = ref.resolveExecutorName();
        if (executor != null && !executor.isBlank()) {
            return executor;
        }
        return id;
    }
}
