package com.winning.ihs.agentrt.sess.flow;

import java.util.List;

/**
 * Session diff event — mirrors TS Session.Event.Diff.
 * Contains DiffPayload, FileDiff, and the EventDiff BusEvent definition.
 */
// 会话差异事件，对应 TS 侧的 Session.Event.Diff，包含差异载荷、文件差异和 BusEvent 定义
public class SessionDiffEvent {

    private SessionDiffEvent() { /* utility class */ }

    // 差异载荷内部类，携带会话标识和文件差异列表
    public static class DiffPayload {
        private String sessionID; // 所属会话标识
        private List<FileDiff> diffs; // 文件差异列表

        public DiffPayload() { }

        public DiffPayload(String sessionID, List<FileDiff> diffs) {
            this.sessionID = sessionID;
            this.diffs = diffs;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public List<FileDiff> getDiffs() { return this.diffs; }
        public void setDiffs(List<FileDiff> diffs) { this.diffs = diffs; }

        public static DiffPayloadBuilder builder() { return new DiffPayloadBuilder(); }
    }

    // 差异载荷构建器内部类
    public static class DiffPayloadBuilder {
        private String sessionID;
        private List<FileDiff> diffs;

        public DiffPayloadBuilder sessionID(String sessionID) { this.sessionID = sessionID; return this; }
        public DiffPayloadBuilder diffs(List<FileDiff> diffs) { this.diffs = diffs; return this; }
        public DiffPayload build() { return new DiffPayload(sessionID, diffs); }
    }

    // 文件差异内部类，描述单个文件的增删改差异
    public static class FileDiff {
        private String file; // 文件路径
        private int additions; // 新增行数
        private int deletions; // 删除行数
        private String status; // 变更状态（如 modified、added、removed）

        public FileDiff() { }

        public FileDiff(String file, int additions, int deletions, String status) {
            this.file = file;
            this.additions = additions;
            this.deletions = deletions;
            this.status = status;
        }

        public String getFile() { return this.file; }
        public void setFile(String file) { this.file = file; }
        public int getAdditions() { return this.additions; }
        public void setAdditions(int additions) { this.additions = additions; }
        public int getDeletions() { return this.deletions; }
        public void setDeletions(int deletions) { this.deletions = deletions; }
        public String getStatus() { return this.status; }
        public void setStatus(String status) { this.status = status; }

        public static FileDiffBuilder builder() { return new FileDiffBuilder(); }
    }

    // 文件差异构建器内部类
    public static class FileDiffBuilder {
        private String file;
        private int additions;
        private int deletions;
        private String status;

        public FileDiffBuilder file(String file) { this.file = file; return this; }
        public FileDiffBuilder additions(int additions) { this.additions = additions; return this; }
        public FileDiffBuilder deletions(int deletions) { this.deletions = deletions; return this; }
        public FileDiffBuilder status(String status) { this.status = status; return this; }
        public FileDiff build() { return new FileDiff(file, additions, deletions, status); }
    }
}