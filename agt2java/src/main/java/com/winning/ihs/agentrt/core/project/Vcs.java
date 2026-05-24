package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * VCS 版本控制操作 — 对应 TS 端 project/Vcs.ts。
 *
 * TS Vcs 封装版本控制系统操作：
 * - status、commit、diff、log、revert
 *
 * Java 适配：通过 ProcessBuilder 调用 git CLI 实现结构化一对一对齐。
 */
public class Vcs {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Vcs.class);

    /** 获取 VCS 状态 — 对应 TS 端 Vcs.status() */
    public static List<String> status(String directory) {
        return runGit(directory, List.of("status", "--porcelain"));  // 精简格式输出 git 状态
    }

    /** 创建提交 — 对应 TS 端 Vcs.commit() */
    public static boolean commit(String directory, String message) {
        List<String> result = runGit(directory, List.of("commit", "-m", message));  // git commit -m message
        return result != null;  // 命令成功时返回 true
    }

    /** 获取差异 — 对应 TS 端 Vcs.diff() */
    public static String diff(String directory) {
        List<String> lines = runGit(directory, List.of("diff"));  // 执行 git diff
        return lines != null ? String.join("\n", lines) : "";  // 合并输出行为完整字符串
    }

    /** 获取日志 — 对应 TS 端 Vcs.log() */
    public static List<String> log(String directory, int maxEntries) {
        return runGit(directory, List.of("log", "--oneline", "-n", String.valueOf(maxEntries)));  // 精简日志格式
    }

    /** 还原文件 — 对应 TS 端 Vcs.revert() */
    public static boolean revert(String directory, String filePath) {
        List<String> result = runGit(directory, List.of("checkout", "--", filePath));  // git checkout -- filePath
        return result != null;
    }

    /** 列出 worktree — 对应 TS 端 Worktree.list，通过 git worktree list --porcelain */
    public static List<String> worktreeList(String directory) {
        return runGit(directory, List.of("worktree", "list", "--porcelain"));  // 精简格式列出 worktree
    }

    /** 添加 worktree — 对应 TS 端 Worktree.create，通过 git worktree add */
    public static Map<String, Object> worktreeAdd(String mainDir, String wtDir, String branchName) {
        // 在 wtDir 创建新分支 branchName 的 worktree（不立即 checkout）
        List<String> result = runGit(mainDir, List.of("worktree", "add", "--no-checkout", "-b", branchName, wtDir));
        if (result == null) return null;  // 命令失败时返回 null
        return Map.of("name", (Object) branchName, "branch", branchName, "directory", wtDir);  // 返回 worktree 信息
    }

    /** 移除 worktree — 对应 TS 端 Worktree.remove，通过 git worktree remove --force */
    public static boolean worktreeRemove(String mainDir, String wtDir) {
        // 先强制移除 worktree
        List<String> result = runGit(mainDir, List.of("worktree", "remove", "--force", wtDir));
        // 再清理并删除关联分支
        runGit(mainDir, List.of("worktree", "prune"));  // 清理失效的 worktree 记录
        // 删除关联分支（从路径提取分支名）
        runGit(mainDir, List.of("branch", "-D",
                wtDir.contains("/") ? wtDir.substring(wtDir.lastIndexOf("/") + 1) : wtDir));
        return result != null;
    }

    /**
     * Run a git command and return its output lines.
     */
    public static List<String> runGit(String directory, List<String> args) {
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add("git");
            cmd.addAll(args);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            if (directory != null && !directory.isEmpty()) {
                pb.directory(new File(directory));
            }
            pb.redirectErrorStream(true);

            Process proc = pb.start();
            String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = proc.waitFor();

            if (exit != 0) {
                log.warn("git {} failed with exit code {}: {}", args.get(0), exit, output.strip());
                return null;
            }

            List<String> lines = new ArrayList<>();
            for (String line : output.split("\n")) {
                lines.add(line.strip());
            }
            return lines;
        } catch (Exception e) {
            log.warn("git {} failed: {}", args.get(0), e.getMessage());
            return null;
        }
    }
}