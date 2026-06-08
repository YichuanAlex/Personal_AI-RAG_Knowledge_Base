package com.winning.ihs.agentrt.base.action;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;

/**
    * 文件树构建工具类 — 从 FileController 拆分
    * 提供递归文件树构建和 diff 输出过滤功能
 */
public final class FileTreeBuilder {

    private FileTreeBuilder() {
        // 工具类，禁止实例化
    }

    /**
        * 递归构建文件树节点列表（扁平化，含 relative path + type）
     */
    public static void buildFileTree(Path base, List<Map<String, Object>> nodes, int maxDepth) throws IOException {
        Files.walkFileTree(base, new SimpleFileVisitor<Path>() {
            // 当前递归深度计数器
            private int depth = 0;

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                depth++;
                // 深度超限时跳过子目录
                if (depth > maxDepth) return FileVisitResult.SKIP_SUBTREE;

                // 跳过隐藏目录及常见忽略目录
                String name = dir.getFileName().toString();
                if (name.startsWith(".") || name.equals("node_modules") || name.equals("target")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }

                // 构建相对路径并添加目录节点
                Path relative = base.relativize(dir);
                nodes.add(Map.of(
                        "name", (Object) name,
                        "path", relative.toString(),
                        "type", "directory",
                        "ignored", false
                ));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) {
                depth--;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String name = file.getFileName().toString();
                Path relative = base.relativize(file);
                nodes.add(Map.of(
                        "name", (Object) name,
                        "path", relative.toString(),
                        "type", "file",
                        "ignored", false
                ));
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
        * 过滤 diff 输出，仅包含指定文件的 diff hunks
     */
    public static String filterDiffForFile(String fullDiff, String filePath) {
        if (fullDiff == null || fullDiff.isEmpty()) return "";
        StringBuilder result = new StringBuilder();
        // 判断是否包含指定文件的 diff hunk
        boolean include = false;
        for (String line : fullDiff.split("\n")) {
            // 每个 diff --git 行标志着新的文件 diff，判断是否包含目标文件路径
            if (line.startsWith("diff --git")) {
                include = line.contains(filePath);
            }
            if (include) result.append(line).append("\n");
        }
        return result.toString();
    }
}