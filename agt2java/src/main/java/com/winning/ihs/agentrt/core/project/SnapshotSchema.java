package com.winning.ihs.agentrt.core.project;

import java.util.List;

/**
 * 快照 Schema 定义 — 对应 TS 端 project/SnapshotSchema.ts。
 * 定义快照相关的数据结构。
 * Java 适配：结构化一对一对齐。
 */
public class SnapshotSchema {

    /** 快照信息 */
    public static class SnapshotInfo {
        private String id;                      // 快照唯一标识
        private String sessionID;               // 关联的 Session ID
        private long timestamp;                 // 快照时间戳
        private String description;             // 快照描述
        private List<String> files = List.of(); // 涉及的文件列表

        public SnapshotInfo() { }

        public SnapshotInfo(String id) {
            this.id = id;
        }

        public String getId() { return this.id; }
        public void setId(String id) { this.id = id; }
        public String getSessionID() { return sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public List<String> getFiles() { return files; }
        public void setFiles(List<String> files) { this.files = files; }
    }

    /** 创建快照请求 */
    public static class SnapshotCreateRequest {
        private String sessionID;               // 关联的 Session ID
        private String description;             // 快照描述

        public SnapshotCreateRequest() { }

        public SnapshotCreateRequest(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
    }

    /** 恢复快照请求 */
    public static class SnapshotRestoreRequest {
        private String snapshotID;              // 要恢复的快照 ID

        public SnapshotRestoreRequest() { }

        public SnapshotRestoreRequest(String snapshotID) {
            this.snapshotID = snapshotID;
        }

        public String getSnapshotID() { return this.snapshotID; }
        public void setSnapshotID(String snapshotID) { this.snapshotID = snapshotID; }
    }
}