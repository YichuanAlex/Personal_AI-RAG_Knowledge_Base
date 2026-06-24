package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;

/**
 * 系统级服务 — 对齐 TS base/sys/HealthRoutes + SettingsRoutes。
 *
 * 提供 health、SSE event 流、全局配置获取/更新、全局实例销毁。
 */
@Service
public class SystemService {

    /** Spring 构造后设置静态实例 */
    public SystemService() { INSTANCE = this; }
    /** 全局静态实例，供非 Spring 管理类直接访问 */
    public static volatile SystemService INSTANCE;
    // 日志记录器
    private static final Logger log = LoggerFactory.getLogger(SystemService.class);

    /**
     * Health check — 对齐 TS global.health: { healthy, version }。
     */
    public Map<String, Object> health() {
        return Map.of(
                "healthy", true,
                "version", "0.1.0-SNAPSHOT"
        );
    }

    /**
     * 创建 SSE event emitter — 对齐 TS global.event (streamSSE)。
     * 复用 GlobalBus 的 emitter 机制，初始发送 server.connected。
     */
    public SseEmitter createEventEmitter() {
        String clientId = "system-" + UUID.randomUUID().toString();
        SseEmitter emitter = GlobalBus.INSTANCE.createEmitter(clientId);

        try {
            emitter.send(SseEmitter.event().data(Map.of(
                    "type", "server.connected",
                    "properties", Map.of()
            )));
        } catch (Exception e) {
            log.warn("Failed to send initial system SSE event: {}", e.getMessage());
        }

        return emitter;
    }

    /**
     * 获取全局配置 — 对齐 TS global.config.get: Config.getGlobal()。
     * 返回完整配置信息，与 /config 路由类似但包含更多全局级字段。
     */
    public Map<String, Object> getGlobalConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Map<String, Object> config = new java.util.LinkedHashMap<>();
        config.put("defaultAgent", props.getDefaultAgent());
        config.put("defaultModel", props.getModel());
        config.put("smallModel", props.getSmallModel());
        config.put("enabledProviders", props.getEnabledProviders());
        config.put("storeMode", props.getStore().getModeName());
        config.put("memoryEnabled", props.getMemory().isEnabled());
        config.put("compactionAuto", props.getCompaction().isAuto());
        config.put("language", props.getLanguage());

        // 服务器配置
        Map<String, Object> server = new java.util.LinkedHashMap<>();
        server.put("port", props.getServer().getPort());
        server.put("host", props.getServer().getHostname());
        config.put("server", server);

        return config;
    }

    /**
     * 更新全局配置 — 对齐 TS global.config.update: Config.updateGlobal()。
     * 有限更新，大部分配置需重启。
     */
    public void updateGlobalConfig(Map<String, Object> config) {
        if (config.containsKey("defaultAgent")) {
            AgentRTProp.INSTANCE.setDefaultAgent((String) config.get("defaultAgent"));
        }
        if (config.containsKey("defaultModel")) {
            AgentRTProp.INSTANCE.setModel((String) config.get("defaultModel"));
        }
        if (config.containsKey("smallModel")) {
            AgentRTProp.INSTANCE.setSmallModel((String) config.get("smallModel"));
        }
        if (config.containsKey("language")) {
            String previous = AgentRTProp.INSTANCE.getLanguage();
            AgentRTProp.INSTANCE.setLanguage((String) config.get("language"));
            if (!previous.equals(AgentRTProp.INSTANCE.getLanguage()) && AgentService.INSTANCE != null) {
                AgentService.INSTANCE.invalidateAgentRegistry();
            }
        }
    }

    /**
     * 全局实例销毁 — 对齐 TS global.dispose: Instance.disposeAll()。
     */
    public boolean disposeAll() {
        log.info("System dispose requested");
        Instance.get().reset();
        GlobalBus.INSTANCE.broadcast("instance.disposed", Map.of("type", "instance.disposed"));
        return true;
    }
}