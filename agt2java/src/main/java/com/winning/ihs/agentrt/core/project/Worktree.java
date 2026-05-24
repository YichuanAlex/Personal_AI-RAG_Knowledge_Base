package com.winning.ihs.agentrt.core.project;

/**
 * Git Worktree 管理 — 对应 TS 端 project/Worktree.ts。
 * 表示一个 Git worktree，用于隔离任务执行。
 * 支持 create、list、remove worktree 操作。
 * Java 适配：结构化一对一对齐。
 */
public class Worktree {

    private String id;          // Worktree 唯一标识
    private String path;        // Worktree 路径
    private String branch;      // Worktree 分支
    private String mainPath;    // 主工作树路径
    private boolean isMain = false;  // 是否为主工作树

    /**
     * 创建 worktree 信息 — 对应 TS 端 Worktree。
     */
    public static Worktree create(String id, String path, String branch) {
        Worktree wt = new Worktree();
        wt.setId(id);       // 设置唯一标识
        wt.setPath(path);   // 设置路径
        wt.setBranch(branch);  // 设置分支
        return wt;
    }

    public Worktree() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
    public String getMainPath() { return mainPath; }
    public void setMainPath(String mainPath) { this.mainPath = mainPath; }
    public boolean isMain() { return isMain; }
    public void setMain(boolean isMain) { this.isMain = isMain; }
}