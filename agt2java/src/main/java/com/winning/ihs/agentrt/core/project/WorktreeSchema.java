package com.winning.ihs.agentrt.core.project;

/**
 * Worktree Schema 定义 — 对应 TS 端 project/WorktreeSchema.ts。
 * 定义工作树相关的数据结构。
 * Java 适配：结构化一对一对齐。
 */
public class WorktreeSchema {

    /** Worktree 信息 */
    public static class WorktreeInfo {
        private String id;      // Worktree 唯一标识
        private String path;    // Worktree 路径
        private String branch;  // Worktree 分支

        public WorktreeInfo() { }

        public WorktreeInfo(String id) {
            this.id = id;
        }

        public String getId() { return this.id; }
        public void setId(String id) { this.id = id; }
        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }
        public String getBranch() { return branch; }
        public void setBranch(String branch) { this.branch = branch; }
    }

    /** 创建 Worktree 请求 */
    public static class WorktreeCreateRequest {
        private String name;    // Worktree 名称
        private String branch;  // Worktree 分支

        public WorktreeCreateRequest() { }

        public WorktreeCreateRequest(String name) {
            this.name = name;
        }

        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getBranch() { return branch; }
        public void setBranch(String branch) { this.branch = branch; }
    }

    /** 移除 Worktree 请求 */
    public static class WorktreeRemoveRequest {
        private String id;              // 要移除的 Worktree ID
        private boolean force = false;  // 是否强制移除

        public WorktreeRemoveRequest() { }

        public WorktreeRemoveRequest(String id) {
            this.id = id;
        }

        public String getId() { return this.id; }
        public void setId(String id) { this.id = id; }
        public boolean isForce() { return force; }
        public void setForce(boolean force) { this.force = force; }
    }
}