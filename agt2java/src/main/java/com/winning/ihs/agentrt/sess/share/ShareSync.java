package com.winning.ihs.agentrt.sess.share;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 分享同步状态管理 — 跟踪各分享链接的同步时间、脏标记和版本号。
 * 对应 TS 侧的分享同步逻辑，确保分享内容变更时能及时同步。
 */
// 分享同步状态管理器，跟踪各分享链接的同步时间、脏标记和版本号
public class ShareSync {

    // 同步状态内部类，记录单个分享链接的同步元数据
    public static class SyncState {
        private String shareID; // 分享链接唯一标识
        private long lastSyncTime; // 最近一次同步时间戳
        private boolean dirty; // 是否有未同步的变更（脏标记）
        private String version; // 当前版本号（每次创建时随机生成）

        public SyncState() { }

        public SyncState(String shareID) {
            this.shareID = shareID;
        }

        public String getShareID() { return this.shareID; }
        public void setShareID(String shareID) { this.shareID = shareID; }
        public long getLastSyncTime() { return lastSyncTime; }
        public void setLastSyncTime(long lastSyncTime) { this.lastSyncTime = lastSyncTime; }
        public boolean isDirty() { return dirty; }
        public void setDirty(boolean dirty) { this.dirty = dirty; }
        public String getVersion() { return version; }
        public void setVersion(String version) { this.version = version; }
    }

    // 内存存储：分享标识 -> 同步状态
    private static final Map<String, SyncState> syncStates = new ConcurrentHashMap<>();

    // 执行同步操作：更新最近同步时间并清除脏标记，若不存在则创建新状态
    public static void sync(String shareID) {
        SyncState state = syncStates.computeIfAbsent(shareID, k -> {
            SyncState s = new SyncState();
            s.setShareID(k);
            s.setVersion(java.util.UUID.randomUUID().toString().substring(0, 8));
            return s;
        });
        state.setLastSyncTime(System.currentTimeMillis());
        state.setDirty(false);
    }

    // 判断指定分享是否需要同步（即是否有脏标记）
    public static boolean needsSync(String shareID) {
        SyncState state = syncStates.get(shareID);
        return state != null && state.isDirty();
    }

    // 标记指定分享为脏状态（需要重新同步），若不存在则创建新状态
    public static void markDirty(String shareID) {
        SyncState state = syncStates.computeIfAbsent(shareID, k -> {
            SyncState s = new SyncState();
            s.setShareID(k);
            s.setVersion(java.util.UUID.randomUUID().toString().substring(0, 8));
            return s;
        });
        state.setDirty(true);
    }

    // 获取指定分享的同步状态
    public static SyncState getSyncState(String shareID) {
        return syncStates.get(shareID);
    }
}