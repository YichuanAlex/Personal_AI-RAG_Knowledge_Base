package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.Map;

/**
 * Facade class for Agent Client Protocol — mirrors TS agent/acproto/Acproto.ts 1:1.
 * Provides IDE/editor integration via ACP (Agent Client Protocol).
 */
public class Acproto {

    public Acproto() { INSTANCE = this; } // 构造时设置全局单例
    public static volatile Acproto INSTANCE; // 全局单例实例
    private static final Logger log = LoggerFactory.getLogger(Acproto.class); // 日志记录器

    void init() { // 初始化 ACP 子系统
        INSTANCE = this;
        log.info("ACP subsystem initialized");
    }

    /** 处理传入的 ACP 请求 */
    public AcprotoSchemas.AcprotoResponse handleRequest(AcprotoSchemas.AcprotoRequest request) {
        log.info("ACP request: type={}", request.getType());
        return AcprotoSchemas.AcprotoResponse.builder()
                .type(request.getType() + ".response")
                .payload(null)
                .error(null)
                .build();
    }

    /** 处理传入的 ACP 事件 */
    public void handleEvent(AcprotoSchemas.AcprotoEvent event) {
        log.info("ACP event: type={}", event.getType());
    }
}