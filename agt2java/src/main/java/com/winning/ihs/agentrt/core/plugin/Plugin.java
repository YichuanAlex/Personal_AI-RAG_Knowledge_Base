package com.winning.ihs.agentrt.core.plugin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Plugin 模型 — 对应 TS 端 agent/plugin/Plugin.ts。
 * 表示一个可加载/卸载的功能插件。
 */
public class Plugin {
    private static final Logger log = LoggerFactory.getLogger(Plugin.class);  // 日志记录器
    private String id;              // 插件唯一标识
    private String name;            // 插件名称
    private String version;         // 插件版本号
    private String path;            // 插件文件路径
    private boolean enabled;        // 是否启用
    private boolean loaded;         // 是否已加载

    /** 加载插件 — 校验 ID 和路径，标记为已加载 */
    public boolean load() {
        // 校验 ID 是否有效
        if (id == null || id.isBlank()) {
            log.warn("Plugin has no id");
            return false;
        }
        // 校验路径是否存在（有路径时）
        if (path != null && !path.isBlank()) {
            Path p = Path.of(path);
            if (!Files.exists(p)) {  // 路径不存在时加载失败
                log.warn("Plugin {} path does not exist: {}", id, path);
                return false;
            }
        }
        // 标记为启用和已加载
        this.enabled = true;
        this.loaded = true;
        log.info("Plugin {} loaded from {}", id, path != null ? path : "classpath");  // 记录加载来源
        return true;
    }

    /** 卸载插件 — 禁用并标记为未加载 */
    public void unload() {
        this.enabled = false;  // 标记为禁用
        this.loaded = false;   // 标记为未加载
        log.info("Plugin {} unloaded", id);
    }


}