package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.Agent;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 记忆工作空间 scope — 与 {@link com.winning.ihs.agentrt.base.model.Memory#directory} 正交。
 * <p>
 * 存库值：{@code ''} / {@code global}（用户通用）、{@code agent:{agentDirId}}、{@code avatar:{avatarDir}}。
 */
public final class MemoryWorkspaceScope {

    public static final String GLOBAL_LABEL = "global";
    /** 存库用空串表示 global（唯一约束友好） */
    public static final String STORAGE_GLOBAL = "";

    public static final String OPTION_DIGITAL_SPACE_AGENT_ID = "digital_space_agent_id";

    private static final Pattern SAFE_ID = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");

    private MemoryWorkspaceScope() {
    }

    public static String storageGlobal() {
        return STORAGE_GLOBAL;
    }

    public static boolean isGlobal(String scope) {
        if (scope == null || scope.isEmpty()) {
            return true;
        }
        return GLOBAL_LABEL.equalsIgnoreCase(scope.trim());
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return STORAGE_GLOBAL;
        }
        String s = raw.trim();
        if (GLOBAL_LABEL.equalsIgnoreCase(s)) {
            return STORAGE_GLOBAL;
        }
        if (s.startsWith("agent:") || s.startsWith("avatar:")) {
            String id = s.substring(s.indexOf(':') + 1).trim();
            if (!SAFE_ID.matcher(id).matches()) {
                throw new IllegalArgumentException("Invalid workspace scope id: " + raw);
            }
            return s.startsWith("agent:") ? agent(id) : avatar(id);
        }
        throw new IllegalArgumentException("Invalid workspace scope: " + raw);
    }

    public static String agent(String agentDirId) {
        validateId(agentDirId, "agentDirId");
        return "agent:" + agentDirId.trim();
    }

    public static String avatar(String avatarDir) {
        validateId(avatarDir, "avatarDir");
        return "avatar:" + avatarDir.trim();
    }

    public static String resolveFromAgent(AgentInfo agent) {
        if (agent == null) {
            return STORAGE_GLOBAL;
        }
        if (AvatarHelper.isAvatar(agent)) {
            Map<String, Object> meta = AvatarHelper.avatarMeta(agent);
            if (meta != null) {
                Object instanceId = meta.get("instanceId");
                if (instanceId instanceof String s && !s.isBlank()) {
                    return avatar(s);
                }
            }
            return avatar(agent.getName() != null ? agent.getName() : "unknown");
        }
        String dirId = digitalSpaceAgentId(agent);
        if (dirId != null && !dirId.isBlank()) {
            return agent(dirId);
        }
        if (agent.getName() != null && !agent.getName().isBlank()) {
            return agent(agent.getName());
        }
        return STORAGE_GLOBAL;
    }

    public static String resolveFromAgentName(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            return STORAGE_GLOBAL;
        }
        AgentInfo info = Agent.get(agentName);
        if (info == null && AgentService.INSTANCE != null) {
            info = AgentService.INSTANCE.getAgent(agentName);
        }
        return resolveFromAgent(info);
    }

    /** DailyJob 等无 RequestCtx 时：取会话最后一条带 agent 的消息。 */
    public static String resolveFromSessionMessages(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return STORAGE_GLOBAL;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg == null || msg.getInfo() == null) {
                continue;
            }
            String agentName = msg.getInfo().getAgent();
            if (agentName != null && !agentName.isBlank()) {
                return resolveFromAgentName(agentName);
            }
        }
        return STORAGE_GLOBAL;
    }

    /**
     * 写入 scope：USER 大类默认 global；PROJECT/FEEDBACK 等绑定当前工作空间。
     */
    public static String scopeForWrite(MemoryType type, String currentScope) {
        String normalized = normalize(currentScope != null ? currentScope : STORAGE_GLOBAL);
        if (type == null) {
            return isGlobal(normalized) ? STORAGE_GLOBAL : normalized;
        }
        return switch (type.getCategory()) {
            case USER -> STORAGE_GLOBAL;
            default -> isGlobal(normalized) ? STORAGE_GLOBAL : normalized;
        };
    }

    public static String digitalSpaceAgentId(AgentInfo agent) {
        if (agent == null || agent.getOptions() == null) {
            return null;
        }
        Object v = agent.getOptions().get(OPTION_DIGITAL_SPACE_AGENT_ID);
        if (v instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        Object root = agent.getOptions().get("workspace_root");
        if (root instanceof String pathStr && !pathStr.isBlank()) {
            Path name = Paths.get(pathStr.trim()).getFileName();
            if (name != null) {
                return name.toString();
            }
        }
        return null;
    }

    private static void validateId(String id, String label) {
        if (id == null || id.isBlank() || !SAFE_ID.matcher(id.trim()).matches()) {
            throw new IllegalArgumentException("Invalid " + label + ": " + id);
        }
    }
}
