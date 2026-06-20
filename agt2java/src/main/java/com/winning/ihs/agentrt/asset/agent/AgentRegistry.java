package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.builtin.AgentDefaults;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agent registry — mirrors TS agent/agents/AgentRegistry.ts 1:1.
 *
 * <p>生产路径委托 {@link AgentService}；无 Spring 上下文时（单元测试）回退到进程内静态表。
 */
public class AgentRegistry {

    private static final Map<String, AgentInfo> localFallback = new ConcurrentHashMap<>();
    private static volatile boolean localInitialized;

    private AgentRegistry() {}

    /** 初始化本地回退注册表 — 对应 TS AgentRegistry.state() 惰性初始化 */
    public static void init() {
        localFallback.clear();
        for (Map.Entry<String, Agent> entry : AgentDefaults.buildMap().entrySet()) {
            localFallback.put(entry.getKey(), entry.getValue().info());
        }
        localInitialized = true;
    }

    /** 根据名称获取智能体 — 对应 TS AgentRegistry.get(name) */
    public static AgentInfo get(String name) {
        AgentService service = AgentService.INSTANCE;
        if (service != null) {
            Agent agent = service.getAgent(name);
            return agent != null ? agent.info() : null;
        }
        ensureLocalInit();
        return localFallback.get(name);
    }

    /** 列出所有智能体 — 对应 TS AgentRegistry.list() */
    public static Map<String, AgentInfo> list() {
        AgentService service = AgentService.INSTANCE;
        if (service != null) {
            Map<String, AgentInfo> agents = new LinkedHashMap<>();
            for (Agent agent : service.listAgents()) {
                agents.put(agent.name(), agent.info());
            }
            return Map.copyOf(agents);
        }
        ensureLocalInit();
        return Map.copyOf(localFallback);
    }

    /** 获取默认智能体 — 对应 TS AgentRegistry.defaultAgent */
    public static AgentInfo defaultAgent() {
        AgentService service = AgentService.INSTANCE;
        if (service != null) {
            Agent agent = service.getDefaultAgent();
            return agent != null ? agent.info() : null;
        }
        ensureLocalInit();
        return localFallback.getOrDefault("build",
                localFallback.values().stream().findFirst().orElse(null));
    }

    /** 注册自定义智能体 — 对应 TS AgentRegistry.register */
    public static void register(String name, AgentInfo info) {
        AgentService service = AgentService.INSTANCE;
        if (service != null) {
            service.getAgentRegistry().put(name, info);
            return;
        }
        ensureLocalInit();
        localFallback.put(name, info);
    }

    private static void ensureLocalInit() {
        if (!localInitialized) {
            init();
        }
    }
}
