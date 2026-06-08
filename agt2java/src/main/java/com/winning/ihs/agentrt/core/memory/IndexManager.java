package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
    * MEMORY.md 索引维护器 — Phase 3-1
    * 双上限：200行 AND 25KB；每行≤150字符
    * 格式：`- [title](path.md) — description`
 */
public class IndexManager {

    private static final Logger log = LoggerFactory.getLogger(IndexManager.class);
    private static final int MAX_LINES = 200;
    private static final int MAX_BYTES = 25 * 1024; // 25KB
    private static final int MAX_LINE_LENGTH = 150;

    private final Path indexFile;

    public IndexManager(Path indexFile) {
        this.indexFile = indexFile;
    }

    /** 追加一行到索引 — 去重(不追加已存在的path) */
    public void append(String line) {
        if (line == null || line.isBlank()) return;
        try {
            List<String> existing = readLines();
            String path = extractPath(line);
            if (path != null && existing.stream().anyMatch(l -> l.contains(path))) {
                return; // 去重
            }
            existing.add(truncateLine(line));
            writeLines(existing);
            enforceLimits();
        } catch (IOException e) {
            log.warn("IndexManager append failed: {}", e.getMessage());
        }
    }

    /** 按path删除一行 */
    public void remove(String path) {
        if (path == null || path.isBlank()) return;
        try {
            List<String> existing = readLines();
            existing.removeIf(l -> l.contains(path));
            writeLines(existing);
        } catch (IOException e) {
            log.warn("IndexManager remove failed: {}", e.getMessage());
        }
    }

    /** 强制双上限和行长度限制 */
    public void enforceLimits() {
        try {
            List<String> lines = readLines();
            // 截断每行
            lines = lines.stream().map(this::truncateLine).toList();
            // 截断行数
            if (lines.size() > MAX_LINES) {
                lines = lines.subList(0, MAX_LINES);
            }
            // 截断总大小
            while (lines.size() > 1 && totalSize(lines) > MAX_BYTES) {
                lines = lines.subList(0, lines.size() - 1);
            }
            writeLines(new ArrayList<>(lines));
        } catch (IOException e) {
            log.warn("IndexManager enforceLimits failed: {}", e.getMessage());
        }
    }

    /** 从索引读取所有 path（去掉.md后缀） */
    public List<String> listPaths() {
        List<String> lines = readLines();
        List<String> paths = new ArrayList<>();
        for (String line : lines) {
            String path = extractPath(line);
            if (path != null) {
                paths.add(path.endsWith(".md") ? path.substring(0, path.length() - 3) : path);
            }
        }
        return paths;
    }

    private List<String> readLines() {
        if (!Files.exists(indexFile)) return new ArrayList<>();
        try {
            return new ArrayList<>(Files.readString(indexFile, StandardCharsets.UTF_8).lines().toList());
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    private void writeLines(List<String> lines) throws IOException {
        Files.createDirectories(indexFile.getParent());
        Files.writeString(indexFile, lines.stream().reduce((a, b) -> a + "\n" + b).orElse("") + "\n",
            StandardCharsets.UTF_8);
    }

    private long totalSize(List<String> lines) {
        return lines.stream().mapToLong(l -> l.length() + 1).sum(); // +1 for newline
    }

    private String truncateLine(String line) {
        if (line.length() <= MAX_LINE_LENGTH) return line;
        return line.substring(0, MAX_LINE_LENGTH - 3) + "...";
    }

    /** 从索引行提取 path — 格式: - [title](path) — desc */
    private String extractPath(String line) {
        int start = line.indexOf('(');
        int end = line.indexOf(')', start);
        if (start >= 0 && end > start) return line.substring(start + 1, end);
        return null;
    }
}