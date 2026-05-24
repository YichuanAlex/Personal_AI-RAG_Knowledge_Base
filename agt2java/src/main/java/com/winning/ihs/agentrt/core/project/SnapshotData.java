package com.winning.ihs.agentrt.core.project;

/**
 * 快照数据记录 — 对应 TS 端 Snapshot.SnapshotData。
 * 从 Snapshot 内部类提取到独立文件。
 */
public class SnapshotData {
    String id;                                  // 快照唯一标识
    String sessionID;                           // 关联的 Session ID
    String gitHeadRef;                          // 快照时的 git HEAD ref
    String directory;                           // 工作目录
    java.util.Map<String, String> fileContents; // 文件内容快照（路径 -> 内容）
    long timestamp;                             // 快照时间戳

    public SnapshotData(String id, String sessionID, String gitHeadRef, String directory,
                        java.util.Map<String, String> fileContents, long timestamp) {
        this.id = id;
        this.sessionID = sessionID;
        this.gitHeadRef = gitHeadRef;
        this.directory = directory;
        this.fileContents = fileContents;
        this.timestamp = timestamp;
    }
}