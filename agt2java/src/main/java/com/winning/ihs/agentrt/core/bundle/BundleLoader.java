package com.winning.ihs.agentrt.core.bundle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.job.def.JobDefScanner;
import com.winning.ihs.agentrt.core.skills.SkillService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bundle 加载器 — 对应 TS 端 agent/bundle/BundleLoader.ts。
 * 从 agentrt.yaml 配置加载 Bundle，管理 Bundle 生命周期。
 */
public class BundleLoader {

    /** 构造时注册全局单例 */
    public BundleLoader() { INSTANCE = this; }
    /** 全局单例引用 */
    public static volatile BundleLoader INSTANCE;  // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(BundleLoader.class);

    /** 已加载的 Bundle 映射表，ID -> Bundle */
    private final ConcurrentHashMap<String, Bundle> loadedBundles = new ConcurrentHashMap<>();

    /** 启动时加载所有已启用的 Bundle */
    public void loadAll() {
        for (BundleConfig config : AgentRTProp.INSTANCE.getBundles()) {
            if (config.isEnabled()) {  // 仅加载已启用的 Bundle
                loadBundle(config.getId());
            }
        }
    }

    /** 按 ID 加载 Bundle — 对应 TS 端 BundleLoader.load() */

    public Bundle loadBundle(String id) {
        // 已加载的 Bundle 直接返回缓存实例
        if (loadedBundles.containsKey(id)) {
            log.info("Bundle {} already loaded", id);
            return loadedBundles.get(id);
        }

        // 从配置中查找匹配的 Bundle
        BundleConfig config = AgentRTProp.INSTANCE.getBundles().stream()
                .filter(b -> b.getId().equals(id) && b.isEnabled())  // 按 ID 和启用状态过滤
                .findFirst()
                .orElse(null);

        if (config == null) {  // 未找到配置或已禁用
            log.warn("Bundle {} not found or disabled", id);
            return null;
        }

        // 校验 Bundle 路径是否存在
        Path bundlePath = Path.of(config.getPath());
        if (!Files.exists(bundlePath)) {
            log.warn("Bundle path does not exist: {}", bundlePath);
            return null;
        }

        // 构建 Bundle 对象并设置属性
        Bundle bundle = new Bundle();
        bundle.setId(config.getId());
        bundle.setPath(config.getPath());
        bundle.setPriority(config.getPriority());
        // 计算路径校验和用于后续变更检测
        String checksum = BundleHotReloadUtils.calculateChecksum(config.getPath());
        bundle.setChecksum(checksum);
        // 执行加载（校验路径 + 标记状态）
        if (bundle.load()) {
            loadedBundles.put(id, bundle);  // 加载成功后存入缓存
            if (JobDefScanner.INSTANCE != null) {
                JobDefScanner.INSTANCE.scanBundle(id, bundlePath);
            }
            log.info("Bundle {} loaded successfully (checksum={})", id, checksum);
            return bundle;
        }
        return null;
    }

    /** 按 ID 重载 Bundle — 卸载、校验和比对、重加载、通知 SkillService */
    public boolean reloadBundle(String id) {
        Bundle oldBundle = loadedBundles.get(id);
        if (oldBundle == null) {  // 未加载的 Bundle 无法重载
            log.warn("Bundle {} not loaded, cannot reload", id);
            return false;
        }

        // 比对校验和，未变更时跳过重载
        String path = oldBundle.getPath();
        String oldChecksum = oldBundle.getChecksum();

        if (!BundleHotReloadUtils.hasChanged(path, oldChecksum)) {  // 校验和未变则跳过
            log.info("Bundle {} unchanged (checksum match), skip reload", id);
            return false;
        }

        // 校验和变化，执行卸载后重载
        log.info("Bundle {} changed, reloading", id);
        unloadBundle(id);  // 先卸载旧 Bundle
        Bundle newBundle = loadBundle(id);  // 再加载新 Bundle
        if (newBundle != null) {
            // 重载成功后刷新 Skill 和 Agent 缓存
            invalidateSkillCache();  // 刷新 Skill 缓存
            invalidateAgentCache();  // 刷新 Agent 缓存
            if (JobDefScanner.INSTANCE != null) {
                JobDefScanner.INSTANCE.scanBundle(id, Path.of(path));
            }
            log.info("Bundle {} reload completed", id);
            return true;
        }
        log.error("Bundle {} reload failed — file may have been deleted", id);
        return false;
    }

    /** 按 ID 卸载 Bundle — 对应 TS 端 BundleLoader.unload() */
    public void unloadBundle(String id) {
        Bundle bundle = loadedBundles.remove(id);  // 从缓存中移除
        if (bundle != null) {
            bundle.unload();  // 执行卸载逻辑
            log.info("Bundle {} unloaded", id);
        }
    }

    /** 列出所有已加载的 Bundle — 对应 TS 端 BundleLoader.list() */
    public List<Bundle> listBundles() {
        return new ArrayList<>(loadedBundles.values());  // 返回缓存中所有 Bundle
    }

    /** 按目录路径查找 Bundle ID — WatchService 事件映射使用 */
    public String findBundleIdByPath(String dirPath) {
        // 先在已加载的 Bundle 中查找
        for (Bundle b : loadedBundles.values()) {
            if (b.getPath().equals(dirPath)) return b.getId();
        }
        // 再在配置中查找未加载的 Bundle
        for (BundleConfig config : AgentRTProp.INSTANCE.getBundles()) {
            if (config.getPath().equals(dirPath)) return config.getId();
        }
        return null;
    }

    /** 刷新 Skill 缓存 */
    private void invalidateSkillCache() {
        try {
            SkillService.INSTANCE.invalidateCache();  // 清除 Skill 缓存
        } catch (Exception e) {
            log.warn("Failed to invalidate skill cache: {}", e.getMessage());
        }
    }

    /** 刷新 Agent 缓存 — 清空注册表后立即重新扫描，若扫描结果为空则回滚 */
    private void invalidateAgentCache() {
        try {
            Map<String, AgentInfo> registry = AgentService.INSTANCE.getAgentRegistry();
            // 清空前备份旧配置 — 用于重新扫描失败时的回滚
            Map<String, AgentInfo> backup = new LinkedHashMap<>(registry);
            registry.clear();  // 清空当前注册表
            // 立即重新扫描而非延迟到下次请求
            AgentService.INSTANCE.listAgents();
            // 验证重新扫描是否产生结果 — 若注册表为空则回滚到旧配置
            if (registry.isEmpty()) {
                log.warn("Agent re-scan produced empty registry, rolling back to previous config");
                registry.putAll(backup);  // 回滚到备份配置
            } else {
                log.info("Agent registry re-scanned successfully ({} agents)", registry.size());  // 重新扫描成功
            }
        } catch (Exception e) {
            log.warn("Failed to invalidate agent cache: {}", e.getMessage());
        }
    }

    /** 获取已加载的 Bundle 映射表 */
    public ConcurrentHashMap<String, Bundle> getLoadedBundles() { return loadedBundles; }
}