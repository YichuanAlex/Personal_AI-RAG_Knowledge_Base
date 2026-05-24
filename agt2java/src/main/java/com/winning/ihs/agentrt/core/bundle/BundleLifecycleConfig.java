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
        // 确保 BundleLoader 单例存在（其构造器会赋值 INSTANCE）
        if (BundleLoader.INSTANCE == null) {
            new BundleLoader();  // 创建并注册全局单例
        }
        // 获取或创建 BundleHotReloader 单例
        BundleHotReloader reloader = BundleHotReloader.INSTANCE;
        if (reloader == null) {
            reloader = new BundleHotReloader(BundleLoader.INSTANCE);  // 传入 BundleLoader 实例
        }
        reloader.init();  // 初始化：加载 Bundle + 启动文件监控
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