package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;

/**
 * 记忆 HTTP 路由定义 — 与 TS memory/MemoryRoute.ts 1:1 对应。
 * TS MemoryRoute 定义记忆相关 HTTP 路由：GET /memory, POST /memory/search, POST /memory/write。
 * Java 版路由由 MemoryController 处理，此类为 1:1 结构对齐占位符。
 */
public class MemoryRoute {

    private static final Logger log =
            LoggerFactory.getLogger(MemoryRoute.class);

    /** 记忆路由由 MemoryController 处理 — 此类为结构对齐占位符 */
    public static final String ROUTE_PREFIX = "/agentrt/memory";
}