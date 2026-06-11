package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Application routes registry — mirrors TS AppRoutes.ts 1:1.
 *
 * @Component, registers all route controllers.
 * Maps route prefixes to controllers.
 */
public class AppRoutes {

    public AppRoutes() { INSTANCE = this; }
    public static volatile AppRoutes INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(AppRoutes.class);

    /** 路由前缀 → Controller 实例的映射表 */
    private final Map<String, Object> routeMap = new LinkedHashMap<>();

    /**
     * Register a controller under a route prefix.
     * Mirrors TS AppRoutes.register(prefix, controller).
     */

    public void register(String prefix, Object controller) {
        routeMap.put(prefix, controller);
        log.info("Registered route prefix '{}' → {}", prefix, controller.getClass().getSimpleName());
    }

    /**
     * Get all registered route prefixes and their controllers.
     */
    public Map<String, Object> getRoutes() {
        return Map.copyOf(routeMap);
    }

    /**
     * Check if a route prefix is registered.
     */
    public boolean hasRoute(String prefix) {
        return routeMap.containsKey(prefix);
    }

    /** 获取全部已注册的路由映射表 */
    public Map<String, Object> getRouteMap() { return routeMap; }
}