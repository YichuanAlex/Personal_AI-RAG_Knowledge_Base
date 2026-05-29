package com.winning.ihs.agentrt.core.bundle;

import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Bundle 热重载生命周期 Spring 配置类。
 * 应用启动时初始化 BundleLoader 并启动 WatchService，
 * 应用停止时优雅关闭监控服务。
 */
@Configuration
public class BundleLifecycleConfig {

    /** 应用启动后初始化 Bundle 加载与文件监控 */
    @PostConstruct
    public void init() {
        var log = org.slf4j.LoggerFactory.getLogger(BundleLifecycleConfig.class);
        // 先 clone git bundle，再加载本地目录（对齐 TS ConfigStateLoader）
        try {
            GitBundleSyncer.ensureConfiguredBundles();
        } catch (Exception e) {
            log.warn("Git bundle ensure on startup failed: {}", e.getMessage());
        }
        if (BundleLoader.INSTANCE == null) {
            new BundleLoader();
        }
        BundleHotReloader reloader = BundleHotReloader.INSTANCE;
        if (reloader == null) {
            reloader = new BundleHotReloader(BundleLoader.INSTANCE);
        }
        reloader.init();
    }

    /** 应用停止前关闭文件监控服务 */
    @PreDestroy
    public void shutdown() {
        BundleHotReloader reloader = BundleHotReloader.INSTANCE;
        if (reloader != null) {
            reloader.shutdown();  // 优雅关闭监控线程和 WatchService
        }
    }
}