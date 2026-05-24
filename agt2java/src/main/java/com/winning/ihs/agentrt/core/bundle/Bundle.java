package com.winning.ihs.agentrt.core.bundle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Bundle 热加载模型 — 对应 TS 端 agent/bundle/Bundle.ts。
 * 表示一个可热加载/卸载的功能模块。
 */
public class Bundle {
    private static final Logger log = LoggerFactory.getLogger(Bundle.class);  // 日志记录器
    private String id;              // Bundle 唯一标识
    private String path;            // Bundle 文件路径
    private boolean enabled;        // 是否启用
    private int priority;           // 加载优先级
    private String uiProtocol;      // UI 协议类型
    private boolean loaded;         // 是否已加载
    private String checksum;        // 文件校验和（用于变更检测）

    /** 默认无参构造器 */
    public Bundle() { }

    /** 全属性构造器 */
    public Bundle(String id, String path, boolean enabled, int priority, String uiProtocol, boolean loaded, String checksum) {
        this.id = id;
        this.path = path;
        this.enabled = enabled;
        this.priority = priority;
        this.uiProtocol = uiProtocol;
        this.loaded = loaded;
        this.checksum = checksum;
    }

    // --- getter/setter ---
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
    public String getUiProtocol() { return uiProtocol; }
    public void setUiProtocol(String uiProtocol) { this.uiProtocol = uiProtocol; }
    public boolean isLoaded() { return loaded; }
    public void setLoaded(boolean loaded) { this.loaded = loaded; }
    public String getChecksum() { return checksum; }
    public void setChecksum(String checksum) { this.checksum = checksum; }

    /** 加载 Bundle — 校验路径并标记为已加载 */
    public boolean load() {
        // 校验路径是否有效
        if (path == null || path.isBlank()) {
            log.warn("Bundle {} has no path", id);
            return false;
        }
        // 校验路径是否存在
        Path p = Path.of(path);
        if (!Files.exists(p)) {
            log.warn("Bundle {} path does not exist: {}", id, path);
            return false;
        }
        // 标记为启用和已加载
        this.enabled = true;
        this.loaded = true;
        log.info("Bundle {} loaded from {}", id, path);
        return true;
    }

    /** 卸载 Bundle — 禁用并标记为未加载 */
    public void unload() {
        this.enabled = false;  // 标记为禁用
        this.loaded = false;   // 标记为未加载
        log.info("Bundle {} unloaded", id);
    }

    /** 创建 Builder 实例 */
    public static Builder builder() { return new Builder(); }

    /** Bundle 的建造者模式类 */
    public static class Builder {
        private String id;              // Bundle 唯一标识
        private String path;            // Bundle 文件路径
        private boolean enabled;        // 是否启用
        private int priority;           // 加载优先级
        private String uiProtocol;      // UI 协议类型
        private boolean loaded;         // 是否已加载
        private String checksum;        // 文件校验和

        public Builder id(String id) { this.id = id; return this; }
        public Builder path(String path) { this.path = path; return this; }
        public Builder enabled(boolean enabled) { this.enabled = enabled; return this; }
        public Builder priority(int priority) { this.priority = priority; return this; }
        public Builder uiProtocol(String uiProtocol) { this.uiProtocol = uiProtocol; return this; }
        public Builder loaded(boolean loaded) { this.loaded = loaded; return this; }
        public Builder checksum(String checksum) { this.checksum = checksum; return this; }
        public Bundle build() { return new Bundle(id, path, enabled, priority, uiProtocol, loaded, checksum); }
    }
}