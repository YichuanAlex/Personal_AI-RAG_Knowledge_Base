package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.sess.flow.SessionDiffEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 快照引擎 — 处理 track/restore/diff 的详细实现。
 * 从 Snapshot.java 提取出来的独立引擎类。
 */
class SnapshotEngine {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(SnapshotEngine.class);

    /** 内存中的快照存储 — 按快照 ID 索引 */
    static final Map<String, SnapshotData> snapshotStore = new ConcurrentHashMap<>();

    /**
     * 对 Session 的工作目录进行文件状态快照。
     * 对应 TS 端 Snapshot.track(sessionID)，通过 git stash + 记录文件列表实现。
     */
    static String track(String sessionID, String directory) {
        String snapshotId = java.util.UUID.randomUUID().toString();  // 生成快照唯一 ID
        long now = System.currentTimeMillis();  // 记录当前时间

        String gitHead = getCurrentGitHead(directory);  // 获取当前 git HEAD ref
        List<String> modifiedFiles = getModifiedFiles(directory);  // 获取修改文件列表

        // 读取所有修改文件的当前内容
        Map<String, String> fileContents = new LinkedHashMap<>();
        for (String filePath : modifiedFiles) {
            try {
                Path fullPath = Paths.get(directory, filePath);
                if (Files.exists(fullPath)) {
                    String content = Files.readString(fullPath);
                    fileContents.put(filePath, content);
                }
            } catch (IOException e) {
                log.warn("Failed to read file for snapshot: {} - {}", filePath, e.getMessage());
            }
        }

        SnapshotData data = new SnapshotData(snapshotId, sessionID, gitHead, directory, fileContents, now);  // 构建快照数据
        snapshotStore.put(snapshotId, data);  // 存入内存缓存

        log.info("Snapshot tracked: {} ({} files) for session {}", snapshotId, fileContents.size(), sessionID);  // 记录快照信息
        return snapshotId;
    }

    /**
     * 从已追踪的快照恢复文件状态。
     */
    static boolean restore(String snapshotId) {
        SnapshotData data = snapshotStore.get(snapshotId);  // 从缓存中查找快照
        if (data == null) {  // 快照不存在时无法恢复
            log.warn("Snapshot not found: {}", snapshotId);
            return false;
        }

        log.info("Restoring snapshot: {} for session {}", snapshotId, data.sessionID);

        for (Map.Entry<String, String> entry : data.fileContents.entrySet()) {
            try {
                Path fullPath = Paths.get(data.directory, entry.getKey());
                if (entry.getValue() != null) {
                    Files.createDirectories(fullPath.getParent());
                    Files.writeString(fullPath, entry.getValue());
                }
            } catch (IOException e) {
                log.warn("Failed to restore file: {} - {}", entry.getKey(), e.getMessage());
            }
        }

        log.info("Snapshot restored: {} ({} files)", snapshotId, data.fileContents.size());
        return true;
    }

    /**
     * 计算当前状态与快照之间的文件差异。
     */
    static List<SessionDiffEvent.FileDiff> diff(String snapshotId) {
        SnapshotData data = snapshotStore.get(snapshotId);  // 从缓存中查找快照
        if (data == null) {
            log.warn("Snapshot not found for diff: {}", snapshotId);
            return List.of();
        }

        List<SessionDiffEvent.FileDiff> diffs = new ArrayList<>();

        for (Map.Entry<String, String> entry : data.fileContents.entrySet()) {
            try {
                Path fullPath = Paths.get(data.directory, entry.getKey());
                if (!Files.exists(fullPath)) {
                    diffs.add(SessionDiffEvent.FileDiff.builder()
                            .file(entry.getKey())
                            .additions(0)
                            .deletions(countLines(entry.getValue()))
                            .status("deleted")
                            .build());
                } else {
                    String currentContent = Files.readString(fullPath);
                    if (!currentContent.equals(entry.getValue())) {
                        int additions = countLines(currentContent) - countLines(entry.getValue());
                        int deletions = additions < 0 ? Math.abs(additions) : 0;
                        additions = Math.max(additions, 0);
                        diffs.add(SessionDiffEvent.FileDiff.builder()
                                .file(entry.getKey())
                                .additions(additions)
                                .deletions(deletions)
                                .status("modified")
                                .build());
                    }
                }
            } catch (IOException e) {
                log.warn("Failed to diff file: {} - {}", entry.getKey(), e.getMessage());
            }
        }

        List<String> currentModified = getModifiedFiles(data.directory);
        for (String filePath : currentModified) {
            if (!data.fileContents.containsKey(filePath)) {
                try {
                    Path fullPath = Paths.get(data.directory, filePath);
                    String content = Files.readString(fullPath);
                    diffs.add(SessionDiffEvent.FileDiff.builder()
                            .file(filePath)
                            .additions(countLines(content))
                            .deletions(0)
                            .status("added")
                            .build());
                } catch (IOException e) {
                    // ignore
                }
            }
        }

        return diffs;
    }

    // ===== 私有辅助方法 =====

    /** 获取指定目录的当前 git HEAD ref */
    private static String getCurrentGitHead(String directory) {
        List<String> result = Vcs.runGit(directory, List.of("rev-parse", "HEAD"));  // 执行 git rev-parse HEAD
        return result != null && !result.isEmpty() ? result.get(0) : "";
    }

    /** 获取指定目录的修改文件列表 */
    private static List<String> getModifiedFiles(String directory) {
        List<String> statusLines = Vcs.status(directory);  // 获取 git status 输出
        if (statusLines == null) return List.of();

        List<String> modifiedFiles = new ArrayList<>();
        for (String line : statusLines) {
            if (line.length() >= 3) {
                String filePath = line.substring(3).strip();
                if (!filePath.isEmpty()) {
                    modifiedFiles.add(filePath);
                }
            }
        }
        return modifiedFiles;
    }

    /** 计算文本行数 */
    private static int countLines(String text) {
        if (text == null || text.isEmpty()) return 0;  // 空文本返回0行
        return text.split("\n").length;  // 按换行符拆分统计行数
    }
}