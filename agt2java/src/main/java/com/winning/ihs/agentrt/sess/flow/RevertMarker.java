package com.winning.ihs.agentrt.sess.flow;

/**
 * Revert marker — mirrors TS Session.Info.revert.
 */
// 回退标记，对应 TS 侧的 Session.Info.revert，记录回退操作的位置和状态
public class RevertMarker {
    private String messageID; // 回退目标消息标识
    private String partID; // 回退目标分片标识
    private String snapshot; // 回退前的快照标识
    private String diff; // 回退产生的文件差异描述

    public RevertMarker() { }

    public RevertMarker(String messageID, String partID, String snapshot, String diff) {
        this.messageID = messageID;
        this.partID = partID;
        this.snapshot = snapshot;
        this.diff = diff;
    }

    public String getMessageID() { return this.messageID; }
    public void setMessageID(String messageID) { this.messageID = messageID; }
    public String getPartID() { return this.partID; }
    public void setPartID(String partID) { this.partID = partID; }
    public String getSnapshot() { return this.snapshot; }
    public void setSnapshot(String snapshot) { this.snapshot = snapshot; }
    public String getDiff() { return this.diff; }
    public void setDiff(String diff) { this.diff = diff; }

    // 构建器模式入口
    public static RevertMarkerBuilder builder() { return new RevertMarkerBuilder(); }

    // 回退标记构建器内部类
    public static class RevertMarkerBuilder {
        private String messageID; private String partID; private String snapshot; private String diff;

        public RevertMarkerBuilder messageID(String messageID) { this.messageID = messageID; return this; }
        public RevertMarkerBuilder partID(String partID) { this.partID = partID; return this; }
        public RevertMarkerBuilder snapshot(String snapshot) { this.snapshot = snapshot; return this; }
        public RevertMarkerBuilder diff(String diff) { this.diff = diff; return this; }
        public RevertMarker build() { return new RevertMarker(messageID, partID, snapshot, diff); }
    }
}