package com.winning.ihs.agentrt.chat.compact;

import java.util.ArrayList;
import java.util.List;

/**
    * 恢复上下文 — 包含恢复所需的各种数据来源
    * <p>
    * 在 L4 摘要完成后，恢复管道从该上下文中提取数据
    * 补充丢失的关键上下文，避免模型"失忆"
    * <p>
    * 当前阶段（未接入引擎），数据来源为空列表或空字符串
    * 实际数据在接入引擎时才填充
 */
public class RecoveryContext {

    /** 会话 ID */
    private String sessionId;

    /** 最近读/写的文件内容摘要列表 */
    private List<String> recentFiles;

    /** 活跃 Skill 名称列表 */
    private List<String> activeSkillNames;

    /** 当前 Plan/TODO 状态文本 */
    private String currentPlan;

    /** 最近用户查询（用于记忆搜索） */
    private String userQuery;

    /** 预定义的记忆文本列表（简化版，接入引擎后替换为 MemoryService 搜索结果） */
    private List<String> predefinedMemories;

    public RecoveryContext() {
        this.recentFiles = new ArrayList<>();
        this.activeSkillNames = new ArrayList<>();
        this.predefinedMemories = new ArrayList<>();
    }

    public RecoveryContext(String sessionId, List<String> recentFiles,
                           List<String> activeSkillNames, String currentPlan,
                           String userQuery, List<String> predefinedMemories) {
        this.sessionId = sessionId;
        this.recentFiles = recentFiles != null ? recentFiles : new ArrayList<>();
        this.activeSkillNames = activeSkillNames != null ? activeSkillNames : new ArrayList<>();
        this.currentPlan = currentPlan;
        this.userQuery = userQuery;
        this.predefinedMemories = predefinedMemories != null ? predefinedMemories : new ArrayList<>();
    }

    // ===== 构建器 =====

    public static RecoveryContextBuilder builder() {
        return new RecoveryContextBuilder();
    }

    public static class RecoveryContextBuilder {
        private String sessionId;
        private List<String> recentFiles = new ArrayList<>();
        private List<String> activeSkillNames = new ArrayList<>();
        private String currentPlan;
        private String userQuery;
        private List<String> predefinedMemories = new ArrayList<>();

        public RecoveryContextBuilder sessionId(String sessionId) {
            this.sessionId = sessionId;
            return this;
        }

        public RecoveryContextBuilder recentFiles(List<String> recentFiles) {
            this.recentFiles = recentFiles != null ? recentFiles : new ArrayList<>();
            return this;
        }

        public RecoveryContextBuilder activeSkillNames(List<String> activeSkillNames) {
            this.activeSkillNames = activeSkillNames != null ? activeSkillNames : new ArrayList<>();
            return this;
        }

        public RecoveryContextBuilder currentPlan(String currentPlan) {
            this.currentPlan = currentPlan;
            return this;
        }

        public RecoveryContextBuilder userQuery(String userQuery) {
            this.userQuery = userQuery;
            return this;
        }

        public RecoveryContextBuilder predefinedMemories(List<String> predefinedMemories) {
            this.predefinedMemories = predefinedMemories != null ? predefinedMemories : new ArrayList<>();
            return this;
        }

        public RecoveryContext build() {
            return new RecoveryContext(sessionId, recentFiles, activeSkillNames,
                    currentPlan, userQuery, predefinedMemories);
        }
    }

    // ===== getters / setters =====

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public List<String> getRecentFiles() {
        return recentFiles;
    }

    public void setRecentFiles(List<String> recentFiles) {
        this.recentFiles = recentFiles != null ? recentFiles : new ArrayList<>();
    }

    public List<String> getActiveSkillNames() {
        return activeSkillNames;
    }

    public void setActiveSkillNames(List<String> activeSkillNames) {
        this.activeSkillNames = activeSkillNames != null ? activeSkillNames : new ArrayList<>();
    }

    public String getCurrentPlan() {
        return currentPlan;
    }

    public void setCurrentPlan(String currentPlan) {
        this.currentPlan = currentPlan;
    }

    public String getUserQuery() {
        return userQuery;
    }

    public void setUserQuery(String userQuery) {
        this.userQuery = userQuery;
    }

    public List<String> getPredefinedMemories() {
        return predefinedMemories;
    }

    public void setPredefinedMemories(List<String> predefinedMemories) {
        this.predefinedMemories = predefinedMemories != null ? predefinedMemories : new ArrayList<>();
    }
}