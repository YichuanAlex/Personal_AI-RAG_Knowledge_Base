package com.winning.ihs.agentrt.core.bundle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;

import java.nio.file.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Bundle 热重载管理器 — 监听文件变更并触发重载。
 * 使用 JDK WatchService 监控 Bundle 目录的文件变动，
 * 检测到变更时自动触发 Bundle 重载。
 */
public class BundleHotReloader {

    /** 全局单例引用 */
    public static volatile BundleHotReloader INSTANCE;  // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(BundleHotReloader.class);

    /** 已注册的 WatchKey 映射，路径 -> WatchKey */
    private final ConcurrentHashMap<String, WatchKey> watchKeys = new ConcurrentHashMap<>();
    /** 运行状态标志 */
    private final AtomicBoolean running = new AtomicBoolean(false);
    /** 文件监控服务 */
    private WatchService watchService;
    /** Bundle 加载器 */
    private BundleLoader bundleLoader;
    /** 监控线程 */
    private Thread watchThread;

    /** 默认构造器，注册单例 */
    public BundleHotReloader() { INSTANCE = this; }

    /** 指定 BundleLoader 的构造器 */
    public BundleHotReloader(BundleLoader bundleLoader) {
        this.bundleLoader = bundleLoader;
        INSTANCE = this;
    }

    /** 初始化：加载所有 Bundle 并开始监控其路径 */
    public void init() {
        BundleLoader loader = getLoader();

        // 加载所有已启用的 Bundle
        loader.loadAll();

        // 为每个 Bundle 路径注册文件监控（递归包含子目录）
        for (BundleConfig config : AgentRTProp.INSTANCE.getBundles()) {
            if (config.isEnabled() && config.getPath() != null) {
                watchRecursive(config.getPath());  // 递归注册监控
            }
        }

        // 无有效监控路径时不启动线程（避免 watchService 为 null 空转）
        if (watchService != null) {
            startWatchThread();
        } else {
            log.info("No bundle paths to watch, skipping watch thread");
        }
    }

    /** 启动 WatchService 事件消费线程 */
    private void startWatchThread() {
        // 防止重复启动
        if (running.getAndSet(true)) {
            log.info("Watch thread already running");
            return;
        }

        // 创建守护线程消费文件变更事件
        watchThread = new Thread(() -> {
            log.info("Bundle watch thread started");
            while (running.get()) {  // 循环消费直到停止
                try {
                    WatchKey key = watchService.take();  // 阻塞等待文件变更事件
                    for (WatchEvent<?> event : key.pollEvents()) {  // 遍历所有事件
                        handleWatchEvent(key, event);  // 处理单个事件
                    }
                    key.reset();  // 重置 WatchKey 以继续接收事件
                } catch (InterruptedException e) {
                    log.info("Watch thread interrupted, stopping");
                    break;
                } catch (Exception e) {
                    log.error("Watch thread error: {}", e.getMessage());
                }
            }
            running.set(false);
            log.info("Bundle watch thread stopped");
        }, "bundle-watch");
        watchThread.setDaemon(true);  // 设置为守护线程，不阻止 JVM 退出
        watchThread.start();
    }

    /** 处理单个 WatchService 文件变更事件 */
    private void handleWatchEvent(WatchKey key, WatchEvent<?> event) {
        WatchEvent.Kind<?> kind = event.kind();
        if (kind == StandardWatchEventKinds.OVERFLOW) return;  // 溢出事件忽略

        // 获取被监控的目录路径
        Path watchedDir = (Path) key.watchable();
        String watchedDirStr = watchedDir.toString();

        // 仅响应文件修改和创建事件
        if (kind != StandardWatchEventKinds.ENTRY_MODIFY && kind != StandardWatchEventKinds.ENTRY_CREATE) return;

        // 查找变更目录所属的 Bundle ID
        BundleLoader loader = getLoader();
        String bundleId = loader.findBundleIdByPath(watchedDirStr);
        if (bundleId == null) {
            // 子目录变更：查找路径所属的父 Bundle
            bundleId = findBundleIdBySubPath(watchedDirStr);
        }
        if (bundleId == null) {  // 未找到对应 Bundle 时记录警告
            log.warn("No bundle found for watched path: {}", watchedDirStr);
            return;
        }

        // 检测到文件变更，触发 Bundle 重载
        log.info("File change detected in bundle {} (event: {})", bundleId, kind.name());
        loader.reloadBundle(bundleId);
    }

    /** 通过子路径查找所属 Bundle ID — 检查变更路径是否以某个 Bundle 根路径开头 */
    private String findBundleIdBySubPath(String subPath) {
        for (BundleConfig config : AgentRTProp.INSTANCE.getBundles()) {
            // 变更路径以 Bundle 路径开头则归属该 Bundle
            if (config.isEnabled() && config.getPath() != null && subPath.startsWith(config.getPath())) {
                return config.getId();
            }
        }
        return null;
    }

    /** 为指定路径注册文件监控服务 */

    public void watch(String path) {
        if (path == null || path.isEmpty()) {  // 路径为空时不监控
            log.warn("Cannot watch null or empty path");
            return;
        }
        try {
            // 创建 WatchService（首次使用时）
            if (watchService == null) {
                watchService = FileSystems.getDefault().newWatchService();
            }
            Path dir = Path.of(path);
            if (!Files.exists(dir)) {  // 路径不存在时不监控
                log.warn("Watch path does not exist: {}", path);
                return;
            }
            // 注册 MODIFY、CREATE、DELETE 三种事件类型
            WatchKey key = dir.register(watchService,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_DELETE);
            watchKeys.put(path, key);  // 存储 WatchKey 以便后续管理
            log.info("Watching bundle path: {}", path);
        } catch (Exception e) {
            log.error("Failed to setup watch for path {}: {}", path, e.getMessage());
        }
    }

    /** 递归监控目录及其所有子目录 */
    public void watchRecursive(String rootPath) {
        watch(rootPath);  // 先监控根目录
        try {
            Path root = Path.of(rootPath);
            if (!Files.exists(root) || !Files.isDirectory(root)) return;  // 根目录不存在或非目录时跳过
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isDirectory)  // 仅监控目录
                     .filter(d -> !d.equals(root))  // 排除根目录（已监控）
                     .forEach(d -> watch(d.toString()));  // 逐个注册子目录监控
            }
        } catch (Exception e) {
            log.warn("Failed to recursively watch {}: {}", rootPath, e.getMessage());
        }
    }

    /** 触发指定 Bundle ID 的热重载 */
    public void reload(String bundleId) {
        if (bundleId == null || bundleId.isEmpty()) {  // ID 为空时不重载
            log.warn("Cannot reload null or empty bundleId");
            return;
        }
        log.info("Hot reloading bundle: {}", bundleId);  // 记录重载动作
        getLoader().reloadBundle(bundleId);  // 通过加载器执行重载
    }

    /** 停止监控并终止监控线程 */
    public void shutdown() {
        running.set(false);  // 设置停止标志
        if (watchThread != null) {
            watchThread.interrupt();  // 中断监控线程
        }
        try {
            if (watchService != null) {
                watchService.close();  // 关闭 WatchService 资源
            }
        } catch (Exception e) {
            log.warn("Error closing WatchService: {}", e.getMessage());
        }
    }

    /** 获取 BundleLoader 实例 — 优先使用注入的，否则使用全局单例 */
    private BundleLoader getLoader() {
        return bundleLoader != null ? bundleLoader : BundleLoader.INSTANCE;
    }

    /** 获取已注册的 WatchKey 映射 */
    public ConcurrentHashMap<String, WatchKey> getWatchKeys() { return watchKeys; }

}