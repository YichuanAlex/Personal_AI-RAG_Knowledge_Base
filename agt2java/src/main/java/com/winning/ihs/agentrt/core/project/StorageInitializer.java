package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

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
     * 是否为 standalone 模式 — standalone 模式下文件为主存储，不写数据库。
     */
    static boolean isStandalone() {
        try {
            var props = AgentRTProp.INSTANCE;
            if (props != null && props.getDeployment() != null) {
                return !"cluster".equals(props.getDeployment().getMode());
            }
        } catch (Exception ignored) {}
        return true; // 默认 standalone 模式
    }

    /**
     * 是否应写会话文件到磁盘 — 对齐 TS shouldWriteSessionToDisk()。
     * standalone → 始终 true；cluster → sessionDisk !== false 时写。
     */
    static boolean shouldWriteSessionToDisk() {
        try {
            var props = AgentRTProp.INSTANCE;
            if (props != null && props.getDeployment() != null) {
                String mode = props.getDeployment().getMode();
                if ("cluster".equals(mode)) {
                    var cluster = props.getDeployment().getCluster();
                    if (cluster != null) {
                        Object val = cluster.get("sessionDisk");
                        // YAML 解析 boolean 值为 Boolean 对象而非 String，需兼容两种类型
                        if (val != null && "false".equalsIgnoreCase(String.valueOf(val))) {
                            return false;
                        }
                    }
                    return true; // cluster 默认写盘（兼容旧行为）
                }
                // standalone 或未知模式 → 始终写盘
                return true;
            }
        } catch (Exception ignored) {}
        return true; // 无法判断时兜底写盘
    }

    /**
     * Resolve storage directory and run pending migrations — mirrors TS Storage.state().
     */
    static StorageState state() {
        if (stateDir != null) return new StorageState(stateDir);

        synchronized (stateLock) {
            if (stateDir != null) return new StorageState(stateDir);

            String dir = DEFAULT_DIR;

            // 读取配置中的自定义 sessionDir
            try {
                var props = AgentRTProp.INSTANCE;
                if (props != null && props.getDeployment() != null) {
                    var standalone = props.getDeployment().getStandalone();
                    if (standalone != null) {
                        Object configured = standalone.get("sessionDir");
                        if (configured != null && !String.valueOf(configured).isEmpty()) {
                            dir = String.valueOf(configured);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to read AgentRTProperties, using default dir", Map.of("dir", dir));
            }

            // 运行迁移（对应 TS 端的迁移循环）
            try {
                Files.createDirectories(Path.of(dir));  // 确保存储目录存在
                Path migrationFile = Path.of(dir, "migration");  // 迁移版本记录文件
                int version = 0;  // 当前迁移版本号
                try {
                    String content = Files.readString(migrationFile);  // 读取迁移版本号
                    version = Integer.parseInt(content.trim());
                } catch (Exception ignored) {
                }

                // 依次运行未执行的迁移步骤
                for (; version < StorageMigrations.MIGRATIONS.length; version++) {
                    log.info("Running storage migration", Map.of("index", version));  // 记录迁移执行
                    try {
                        StorageMigrations.MIGRATIONS[version].run(dir);  // 执行迁移
                    } catch (Exception e) {
                        log.error("Migration failed", Map.of("index", version, "error", e.getMessage()));
                    }
                    Files.writeString(migrationFile, String.valueOf(version + 1));  // 更新迁移版本号
                }
            } catch (IOException e) {
                log.error("Storage migration error", Map.of("error", e.getMessage()));
            }

            stateDir = dir;  // 缓存已解析的目录
            log.info("Storage initialized", Map.of("dir", dir));  // 记录初始化完成
            return new StorageState(stateDir);
        }
    }
}