package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数字分身定义 — 继承 {@link AgentInfo}，在 agent 配置之上携带用户/实例/workspace 等分身字段。
 *
 * <p>一个用户（{@link #userId}）可拥有多个 {@link AvatarInfo}（按 {@link #instanceId} 区分）。
 * 加载完成后会同步 {@code options.__avatar}，供尚未迁移的 API/前端继续读取。
 */
public class AvatarInfo extends AgentInfo {

    /** 所属用户 ID（请求上下文或 doppel 仓目录对应用户）。 */
    private String userId;
    /** 分身实例 ID，通常与 {@link #getName()} 一致。 */
    private String instanceId;
    /** 展示用人格名（可选）。 */
    private String instanceName;
    /** doppel 用户仓下的分身目录名。 */
    private String avatarDir;
    /** 工作空间根目录（materialsRoot / cwd）。 */
    private String workspaceRoot;
    /** 外观配置（含 avatar_url 等）。 */
    private Map<String, Object> appearance;
    /** 解析后的头像 HTTP URL。 */
    private String avatarUrl;
    /** 语音配置。 */
    private Map<String, Object> voice;
    /** 知识库绑定列表。 */
    private List<Object> knowledgeBindings;

    public AvatarInfo() {
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public void setInstanceId(String instanceId) {
        this.instanceId = instanceId;
    }

    public String getInstanceName() {
        return instanceName;
    }

    public void setInstanceName(String instanceName) {
        this.instanceName = instanceName;
    }

    public String getAvatarDir() {
        return avatarDir;
    }

    public void setAvatarDir(String avatarDir) {
        this.avatarDir = avatarDir;
    }

    public String getWorkspaceRoot() {
        return workspaceRoot;
    }

    public void setWorkspaceRoot(String workspaceRoot) {
        this.workspaceRoot = workspaceRoot;
    }

    public Map<String, Object> getAppearance() {
        return appearance;
    }

    public void setAppearance(Map<String, Object> appearance) {
        this.appearance = appearance;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public Map<String, Object> getVoice() {
        return voice;
    }

    public void setVoice(Map<String, Object> voice) {
        this.voice = voice;
    }

    public List<Object> getKnowledgeBindings() {
        return knowledgeBindings;
    }

    public void setKnowledgeBindings(List<Object> knowledgeBindings) {
        this.knowledgeBindings = knowledgeBindings;
    }

    /** 判断是否为数字分身（强类型或 legacy {@code options.__avatar}）。 */
    public static boolean isAvatar(AgentInfo agent) {
        if (agent instanceof AvatarInfo) return true;
        if (agent == null || agent.getOptions() == null) return false;
        return agent.getOptions().get("__avatar") instanceof Map<?, ?>;
    }

    /** 展示名：优先 displayName / instanceName，否则回退 name。 */
    public static String displayName(AgentInfo agent) {
        if (agent instanceof AvatarInfo avatar) {
            if (avatar.getDisplayName() != null && !avatar.getDisplayName().isBlank()) {
                return avatar.getDisplayName();
            }
            if (avatar.getInstanceName() != null && !avatar.getInstanceName().isBlank()) {
                return avatar.getInstanceName();
            }
            return avatar.getName();
        }
        if (agent == null) return null;
        if (agent.getDisplayName() != null && !agent.getDisplayName().isBlank()) {
            return agent.getDisplayName();
        }
        Map<String, Object> meta = legacyAvatarMeta(agent);
        if (meta != null) {
            Object instanceName = meta.get("instanceName");
            if (instanceName instanceof String s && !s.isBlank()) return s;
        }
        return agent.getName();
    }

    /** 当前请求是否绑定数字分身 workspace（分身不使用记忆系统）。 */
    public static boolean isAvatarSession() {
        com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef ref =
                com.winning.ihs.agentrt.base.server.RequestCtx.currentDgSpaceRef();
        return ref != null && ref.type() == com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef.SpaceType.AVATAR;
    }

    /** 将分身字段写回 {@code options.__avatar}，保持与历史 JSON 结构兼容。 */
    public void syncAvatarOptions() {
        Map<String, Object> meta = toAvatarMetaMap();
        Map<String, Object> opts = getOptions() != null
                ? new LinkedHashMap<>(getOptions()) : new LinkedHashMap<>();
        opts.put("__avatar", meta);
        setOptions(opts);
    }

    /** 转为历史 {@code __avatar} Map 结构。 */
    public Map<String, Object> toAvatarMetaMap() {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (userId != null) meta.put("userId", userId);
        if (instanceId != null) meta.put("instanceId", instanceId);
        if (instanceName != null) meta.put("instanceName", instanceName);
        if (avatarDir != null) meta.put("avatarDir", avatarDir);
        if (workspaceRoot != null) meta.put("workspace_root", workspaceRoot);
        if (appearance != null) meta.put("appearance", appearance);
        if (avatarUrl != null) meta.put("avatarUrl", avatarUrl);
        if (voice != null) meta.put("voice", voice);
        if (knowledgeBindings != null) meta.put("knowledgeBindings", knowledgeBindings);
        return meta;
    }

    /** 从带 {@code __avatar} 的 {@link AgentInfo} 解析为强类型（非分身返回 null）。 */
    @SuppressWarnings("unchecked")
    public static AvatarInfo fromAgentInfo(AgentInfo agent) {
        if (agent == null) return null;
        if (agent instanceof AvatarInfo avatar) return avatar;
        Map<String, Object> meta = legacyAvatarMeta(agent);
        if (meta == null) return null;

        AvatarInfo info = new AvatarInfo();
        copyAgentFields(agent, info);
        info.setUserId(stringVal(meta.get("userId")));
        info.setInstanceId(stringVal(meta.get("instanceId")));
        if (info.getInstanceId() == null) info.setInstanceId(agent.getName());
        info.setInstanceName(stringVal(meta.get("instanceName")));
        info.setAvatarDir(stringVal(meta.get("avatarDir")));
        info.setWorkspaceRoot(stringVal(meta.get("workspace_root")));
        if (meta.get("appearance") instanceof Map<?, ?> m) {
            info.setAppearance(new LinkedHashMap<>((Map<String, Object>) m));
        }
        info.setAvatarUrl(stringVal(meta.get("avatarUrl")));
        if (meta.get("voice") instanceof Map<?, ?> m) {
            info.setVoice(new LinkedHashMap<>((Map<String, Object>) m));
        }
        if (meta.get("knowledgeBindings") instanceof List<?> list) {
            info.setKnowledgeBindings(new ArrayList<>(list));
        }
        info.syncAvatarOptions();
        return info;
    }

    private static void copyAgentFields(AgentInfo from, AgentInfo to) {
        to.setName(from.getName());
        to.setDisplayName(from.getDisplayName());
        to.setDescription(from.getDescription());
        to.setMode(from.getMode());
        to.setNative(from.getNative());
        to.setHidden(from.getHidden());
        to.setModel(from.getModel());
        to.setVariant(from.getVariant());
        to.setPrompt(from.getPrompt());
        to.setOptions(from.getOptions() != null ? new LinkedHashMap<>(from.getOptions()) : new LinkedHashMap<>());
        to.setSteps(from.getSteps());
        to.setTemperature(from.getTemperature());
        to.setTopP(from.getTopP());
        to.setColor(from.getColor());
        to.setSkills(from.getSkills());
        to.setA2ui(from.getA2ui());
        to.setTools(from.getTools());
        to.setMcp(from.getMcp());
        to.setRest(from.getRest());
        to.setDbs(from.getDbs());
        to.setJobs(from.getJobs());
        to.setMaxDepth(from.getMaxDepth());
        to.setDefault(from.isDefault());
    }

    private static String stringVal(Object value) {
        return value instanceof String s && !s.isBlank() ? s.trim() : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> legacyAvatarMeta(AgentInfo agent) {
        if (agent instanceof AvatarInfo avatar) {
            return avatar.toAvatarMetaMap();
        }
        if (agent == null || agent.getOptions() == null) return null;
        Object avatar = agent.getOptions().get("__avatar");
        if (avatar instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    public static AvatarInfoBuilder avatarBuilder() {
        return new AvatarInfoBuilder();
    }
}
