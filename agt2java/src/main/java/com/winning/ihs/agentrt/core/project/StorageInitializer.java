package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 存储初始化器 — 处理 reset/state 初始化逻辑。
 * 从 Storage.java 提取出来的独立初始化类。
 */
class StorageInitializer {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(StorageInitializer.class);

    /** 缓存：已解析的存储目录 */
    private static volatile String stateDir;  // volatile 保证多线程可见性
    /** 状态锁，用于双重检查锁定 */
    private static final Object stateLock = new Object();

    /** 默认存储根目录（对应 TS 端 DEFAULT_SESSION_DIR = ".run/data"） */
    static final String DEFAULT_DIR = ".run/data";

    /**
     * Reset storage state — used in tests to clear cached dir.
     */
    static void reset() {
        synchronized (stateLock) {
            stateDir = null;
        }
    }

    /**
     * 是否为 disk 存储模式 — disk 模式下 JSON 文件为主存储，不写数据库。
     */
    static boolean isDisk() {
        try {
            var props = AgentRTProp.INSTANCE;
            if (props != null && props.getStore() != null) {
                return props.getStore().isDisk();
            }
        } catch (Exception ignored) {}
        return false; // 与 StoreConfig 默认 db 一致
    }

    /**
     * 是否应写会话文件到磁盘 — 对齐 TS shouldWriteSessionToDisk()。
     * 简化后不再区分 deployment.cluster.sessionDisk，统一写盘。
     */
    static boolean shouldWriteSessionToDisk() {
        return true;
    }

    /**
     * 解析存储目录并确保基础子目录存在。
     */
    static StorageState state() {
        if (stateDir != null) return new StorageState(stateDir);

        synchronized (stateLock) {
            if (stateDir != null) return new StorageState(stateDir);

            String dir = DEFAULT_DIR;

            try {
                dir = RunDirResolver.resolveSessionDir(AgentRTProp.INSTANCE).toString();
            } catch (Exception e) {
                log.warn("Failed to resolve sessionDir via RunDirResolver, using default dir", Map.of("dir", dir));
            }

            try {
                Path root = Path.of(dir);
                Files.createDirectories(root);
                for (String sub : new String[]{"session", "message", "part", "todo", "interact", "project", "job"}) {
                    Files.createDirectories(root.resolve(sub));
                }
            } catch (IOException e) {
                log.error("Storage init error", Map.of("error", e.getMessage()));
            }

            stateDir = dir;
            log.info("Storage initialized", Map.of("dir", dir));
            return new StorageState(stateDir);
        }
    }
}