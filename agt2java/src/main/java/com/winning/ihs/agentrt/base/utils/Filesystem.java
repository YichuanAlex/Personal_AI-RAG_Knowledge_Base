package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * 文件系统辅助工具：路径存在性、规范化、向上查找与遍历。
 * Mirrors TS Filesystem.ts 1:1.
 *
 * 注意：TS 版本依赖 Bun.file/Bun.Glob 等异步 API，
 * Java 版使用 java.nio.file 同步 + CompletableFuture 异步包装，
 * 功能逻辑保持一致。
 */
public class Filesystem {

    private static final Logger log = LoggerFactory.getLogger(Filesystem.class);

    /**
     * 路径是否存在（文件或目录均可；不存在则 false）。
     */
    public static boolean exists(String p) {
        return Files.exists(Paths.get(p));
    }

    /**
     * 异步版 exists，返回 CompletableFuture。
     */
    public static CompletableFuture<Boolean> existsAsync(String p) {
        return CompletableFuture.completedFuture(exists(p));
    }

    /**
     * 路径是否为目录。
     */
    public static boolean isDir(String p) {
        return Files.isDirectory(Paths.get(p));
    }

    /**
     * 异步版 isDir，返回 CompletableFuture。
     */
    public static CompletableFuture<Boolean> isDirAsync(String p) {
        return CompletableFuture.completedFuture(isDir(p));
    }

    /**
     * Windows 下归一化路径大小写（realpath），避免与 LSP 返回路径不一致。
     * 非 Windows 直接返回原路径。
     */
    public static String normalizePath(String p) {
        if (!isWindows()) return p;
        try {
            return Paths.get(p).toRealPath().toString();
        } catch (Exception e) {
            return p;
        }
    }

    /**
     * 两路径是否在同一棵目录树下有重叠（任一为另一前缀或相等）。
     */
    public static boolean overlaps(String a, String b) {
        Path pathA = Paths.get(a).normalize();
        Path pathB = Paths.get(b).normalize();
        Path relA = pathA.relativize(pathB);
        Path relB = pathB.relativize(pathA);
        // 如果相对路径不以 ".." 开头，说明有重叠
        return !relA.startsWith("..") || !relB.startsWith("..") || relA.toString().isEmpty() || relB.toString().isEmpty();
    }

    /**
     * `child` 是否位于 `parent` 目录下（含相等时 relative 为空）。
     */
    public static boolean contains(String parent, String child) {
        Path rel = Paths.get(parent).normalize().relativize(Paths.get(child).normalize());
        return !rel.startsWith("..");
    }

    /**
     * 从 `start` 向上直到根（或 `stop`），收集每层存在的 `target` 文件名路径。
     */
    public static List<String> findUp(String target, String start, String stop) {
        List<String> result = new ArrayList<>();
        String current = start;
        while (true) {
            String search = Paths.get(current, target).toString();
            if (exists(search)) result.add(search);
            if (stop != null && stop.equals(current)) break;
            String parent = new File(current).getParent();
            if (parent == null || parent.equals(current)) break;
            current = parent;
        }
        return result;
    }

    /**
     * 从 `start` 向上直到根（或 `stop`），无 stop 参数版本。
     */
    public static List<String> findUp(String target, String start) {
        return findUp(target, start, null);
    }

    /**
     * 自 `start` 向上每层目录扫描，汇总所有匹配 glob pattern 的文件绝对路径。
     * 简化版 glob：使用 java.nio.file.Files.walk + 后缀/名称匹配。
     */
    public static List<String> globUp(String pattern, String start, String stop) {
        List<String> result = new ArrayList<>();
        String current = start;
        while (true) {
            try {
                Path dir = Paths.get(current);
                if (Files.isDirectory(dir)) {
                    // 使用简单 glob 匹配：将 pattern 转为后缀匹配
                    String suffix = pattern.startsWith("*") ? pattern.substring(1) : pattern;
                    try (Stream<Path> walk = Files.walk(dir, 1)) {
                        walk.filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().endsWith(suffix)
                                        || p.getFileName().toString().equals(pattern)
                                        || matchesGlob(p.getFileName().toString(), pattern))
                                .map(p -> p.toAbsolutePath().toString())
                                .forEach(result::add);
                    }
                }
            } catch (Exception e) {
                // 非法路径跳过该层
            }
            if (stop != null && stop.equals(current)) break;
            String parent = new File(current).getParent();
            if (parent == null || parent.equals(current)) break;
            current = parent;
        }
        return result;
    }

    /**
     * 无 stop 参数版本。
     */
    public static List<String> globUp(String pattern, String start) {
        return globUp(pattern, start, null);
    }

    // ===== Internal helpers =====

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    /**
     * 简单 glob 匹配：支持 * 通配符。
     */
    private static boolean matchesGlob(String name, String pattern) {
        // Convert simple glob to regex (* → .*)
        String regex = pattern
                .replace(".", "\\.")
                .replace("*", ".*")
                .replace("?", ".");
        return name.matches(regex);
    }
}