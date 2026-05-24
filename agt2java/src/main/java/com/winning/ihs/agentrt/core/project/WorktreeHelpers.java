package com.winning.ihs.agentrt.core.project;

import java.util.List;

/**
 * Worktree 辅助方法 — 对应 TS 端 project/WorktreeHelpers.ts。
 * 提供 Worktree 管理的实用工具方法。
 * Java 适配：结构化一对一对齐。
 */
public class WorktreeHelpers {

    /**
     * 清理 Worktree 名称 — 对应 TS 端 WorktreeHelpers。
     * 只保留字母、数字、下划线和连字符，其他字符替换为下划线。
     */
    public static String sanitizeName(String name) {
        return name.replaceAll("[^a-zA-Z0-9_-]", "_");  // 非法字符替换为下划线
    }

    /**
     * 获取 Worktree 目录路径 — 对应 TS 端 WorktreeHelpers。
     * 格式：basePath/.worktrees/sanitizedName
     */
    public static String getWorktreePath(String basePath, String name) {
        return basePath + "/.worktrees/" + sanitizeName(name);  // 在 .worktrees 子目录下存放
    }

    /**
     * 检查路径是否为 Worktree — 对应 TS 端 WorktreeHelpers。
     * 路径中包含 /.worktrees/ 即为 Worktree。
     */
    public static boolean isWorktree(String path) {
        return path.contains("/.worktrees/");  // 检查路径中是否包含 .worktrees 目录
    }
}