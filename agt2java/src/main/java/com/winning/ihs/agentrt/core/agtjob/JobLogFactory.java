package com.winning.ihs.agentrt.core.agtjob;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

/**
 * Job 日志工厂 — 对应 TS 端 base/job/log/JobLogFactory.ts。
 *
 * TS JobLogFactory 根据部署配置创建或返回缓存的 JobLogStore：
 * - standalone + jobLog 启用 -> FileJobLogStore
 * - standalone + jobLog 禁用 -> NoOpJobLogStore
 * - cluster + jobLog 启用 -> PgJobLogStore（Java 尚未实现）
 *
 * Java 适配：简化版本，不依赖 Spring Boot 上下文。
 * 静态 get()/close() 方法对应 TS 行为：
 * - get() 返回缓存存储，或通过 create() 创建新存储
 * - create() 根据配置决定存储类型
 * - close() 关闭当前存储并清空缓存
 *
 * 测试用途：提供 create(JobLogConfig) 可直接传入配置。
 */
public class JobLogFactory {

    /** 缓存的日志存储实例 */
    private static volatile JobLogStore _store = null;  // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(JobLogFactory.class);

    /**
     * 根据配置创建 JobLogStore — 对应 TS 端 JobLogFactory.create()。
     *
     * @param config JobLogConfig，包含启用标志和路径设置
     * @return 合适的 JobLogStore 实现类
     */
    public static JobLogStore create(JobLogConfig config) {
        // 配置为空或未启用时返回空操作存储
        if (config == null || !config.enabled) {
            log.info("creating NoOpJobLogStore (jobLog disabled)");
            return new NoOpJobLogStore();
        }

        // 配置了目录和文件名时创建文件存储
        if (config.dir != null && config.filename != null) {
            String jobLogPath = config.dir + "/" + config.filename;  // 组合完整日志文件路径
            Path path = Paths.get(jobLogPath);
            try {
                Files.createDirectories(path.getParent());  // 创建日志文件所在目录
                log.info("creating FileJobLogStore", Map.of("jobLogPath", jobLogPath));
                return new FileJobLogStore(jobLogPath);
            } catch (Exception e) {
                // 创建文件存储失败时降级为空操作存储
                log.warn("Failed to create FileJobLogStore: " + e.getMessage());
                return new NoOpJobLogStore();
            }
        }

        // 未配置路径时返回空操作存储
        log.info("creating NoOpJobLogStore (no path configured)");
        return new NoOpJobLogStore();
    }

    /**
     * 获取缓存存储或创建新存储 — 对应 TS 端 JobLogFactory.get()。
     *
     * @param config JobLogConfig，若无缓存存储时用于创建新存储
     * @return 缓存的或新创建的 JobLogStore
     */
    public static JobLogStore get(JobLogConfig config) {
        if (_store != null) return _store;  // 返回已缓存的存储实例
        _store = create(config);  // 无缓存则创建新实例
        return _store;
    }

    /**
     * 关闭缓存存储并清空缓存 — 对应 TS 端 JobLogFactory.close()。
     */
    public static void close() {
        if (_store != null) {
            _store.close();  // 关闭现有存储实例
        }
        _store = null;  // 清空缓存引用
    }

    // ===== JobLogConfig — 对应 TS 端 deployment.standalone.jobLog 配置结构 =====

    /**
     * Job 日志配置 — 对应 TS 端 deployment 配置中 jobLog 部分。
     */
    public static class JobLogConfig {
        public boolean enabled;     // 是否启用 jobLog
        public String dir;          // 日志文件目录
        public String filename;     // 日志文件名

        public JobLogConfig() {}

        public JobLogConfig(boolean enabled, String dir, String filename) {
            this.enabled = enabled;
            this.dir = dir;
            this.filename = filename;
        }
    }
}