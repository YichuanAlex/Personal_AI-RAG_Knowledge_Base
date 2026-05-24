package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.sess.flow.SessionDiffEvent;

import java.util.List;
import java.util.Map;

/**
 * 快照管理 — 对应 TS 端 project/Snapshot.ts。
 *
 * TS Snapshot：
 * - track()：对当前工作目录文件状态拍照（git stash + 记录）
 * - restore()：从之前跟踪的快照恢复文件状态
 * - diff()：计算两个快照间的文件差异
 * - create()：创建快照信息对象
 *
 * Java 适配：使用 git CLI + 内存文件状态追踪。
 * 每个追踪的快照记录 git HEAD ref + 修改的文件路径列表。
 *
 * 详细实现委托给 SnapshotEngine。
 */
public class Snapshot {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Snapshot.class);

    private String id;                    // 快照唯一标识
    private String sessionID;             // 关联的 Session ID
    private long timestamp;               // 快照时间戳
    private String description;           // 快照描述
    private List<String> filePaths = List.of();  // 快照涉及的文件路径列表

    /**
     * 创建快照信息 — 对应 TS 端 Snapshot.create()。
     */
    public static Snapshot create(String sessionID, String description) {
        Snapshot snapshot = new Snapshot();
        snapshot.setId(java.util.UUID.randomUUID().toString());  // 生成唯一 ID
        snapshot.setSessionID(sessionID);                        // 设置 Session ID
        snapshot.setTimestamp(System.currentTimeMillis());        // 记录当前时间戳
        snapshot.setDescription(description);                    // 设置描述
        return snapshot;
    }

    public Snapshot() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public List<String> getFilePaths() { return filePaths; }
    public void setFilePaths(List<String> filePaths) { this.filePaths = filePaths; }

    // ===== 委托给 SnapshotEngine =====

    /** 追踪快照 — 委托给 SnapshotEngine.track() */
    public static String track(String sessionID, String directory) {
        return SnapshotEngine.track(sessionID, directory);
    }

    /** 恢复快照 — 委托给 SnapshotEngine.restore() */
    public static boolean restore(String snapshotId) {
        return SnapshotEngine.restore(snapshotId);
    }

    /** 计算快照差异 — 委托给 SnapshotEngine.diff() */
    public static List<SessionDiffEvent.FileDiff> diff(String snapshotId) {
        return SnapshotEngine.diff(snapshotId);
    }
}